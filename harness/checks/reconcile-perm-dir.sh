#!/usr/bin/env bash
# harness/checks/reconcile-perm-dir.sh — 权限目录三方对账（只读，零写入）
#
# 权限目录 = sys_menu 里 perms 前缀 grp:/menu:/page:/act: 的行（SystemConstants.DIR_PREFIXES）。
# 双写纪律：目录行必须 migration + seed auth.sql §3 同批同值（V48 纪律）——生产 Flyway-only 从不灌
# seed，光落 seed 到不了生产。本脚本把三端钉在一起：seed §3 ↔ 迁移终态 ↔ 库。
#
# 用法:
#   bash harness/checks/reconcile-perm-dir.sh                 # 静态(默认): seed 目录键集 vs 迁移目录键终态
#                                                      #   (INSERT 全集 − DELETE 退役 id)，不等逐键列出 exit 1
#   bash harness/checks/reconcile-perm-dir.sh --check-stdin   # stdin 每行一个「库里实际的目录 perms 键」，与仓内
#                                                      #   期望终态(迁移终态，静态模式保证 seed==迁移)比对，
#                                                      #   列出缺失/多余键，不等 exit 1。供 release.sh 走
#                                                      #   ssh 远端拉键集后本地比对用。
#   bash harness/checks/reconcile-perm-dir.sh --db            # 连库两查: ①库目录键 vs 仓内期望终态；②断环——
#                                                      #   角色载体(sys_field_data biz_object='sysadmin.role'
#                                                      #   的 points)有、目录无的键，逐角色列出
#   bash harness/checks/reconcile-perm-dir.sh --selftest      # 解析器自证(老式/OVERRIDING INSERT、DELETE 扣减、
#                                                      #   漂移与断环检测)，门禁与改脚本后跑
#   选项: --seed <auth.sql 路径>  --migrations <迁移目录>   # 覆盖默认路径(门禁 fixture 用)
#
# 解析口径(按行 pragmatically，非 SQL 解析器): 只认 INSERT INTO sys_menu 语句体内以 (数字, 开头的
# 元组行；目录键按引号内 grp|menu|page|act: 前缀识别(与库端正则同口径)，若依风格 system:* 键自然
# 排除；seed 侧后写覆盖前写(= seed ON CONFLICT DO UPDATE 回基线语义)。迁移里若出现 UPDATE sys_menu
# 动 perms 会显式报错(现仓不存在，防解析器静默说谎)。
#
# 连接(--db): OA_PSQL 覆盖整条 psql 命令(docker exec 场景)，
#   或 OA_PG_HOST/PORT/DB/USER/PASSWORD 五元(缺省 dev 库语义，口令不进仓)。本脚本对库只 SELECT。
set -euo pipefail
export LC_ALL=C

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SEED="$ROOT/server/db/seed/auth.sql"
MIGDIR="$ROOT/server/src/main/resources/db/migration"
MODE="static"

while [ $# -gt 0 ]; do
  case "$1" in
    --check-stdin) MODE="stdin" ;;
    --db)          MODE="db" ;;
    --selftest)    MODE="selftest" ;;
    --seed)        SEED="${2:?--seed 缺路径}"; shift ;;
    --migrations)  MIGDIR="${2:?--migrations 缺目录}"; shift ;;
    *) echo "✘ 未知参数: $1" >&2; exit 2 ;;
  esac
  shift
done

die() { echo "✘ $*" >&2; exit 2; }
trim() { local s="$1"; s="${s#"${s%%[![:space:]]*}"}"; s="${s%"${s##*[![:space:]]}"}"; printf '%s' "$s"; }

# bash 3.2 兼容(Mac 门禁机 /bin/bash 无关联数组): id 恒为数字, 用动态变量名承载 id → perms
map_set() { printf -v "DIR_ID_PERMS_$1" '%s' "$2"; }
map_unset() { unset "DIR_ID_PERMS_$1"; }
map_values() {
  local name
  for name in $(compgen -A variable | grep '^DIR_ID_PERMS_' || true); do
    printf '%s\n' "${!name}"
  done
}
map_reset() {
  local name
  for name in $(compgen -A variable | grep '^DIR_ID_PERMS_' || true); do
    unset "$name"
  done
}

# 元组行的目录 perms: 取第一个引号内 grp|menu|page|act: 前缀串（载体/路径/组件字段均非此前缀，
# 目录键只在 perms 列出现；与库端 perms ~ '^(grp|menu|page|act):' 同口径）
dir_perms_of() {
  local line="$1" re
  re="'(grp|menu|page|act):[^']*'"
  if [[ $line =~ $re ]]; then
    printf '%s' "${BASH_REMATCH[0]//\'}"
  fi
}

parse_delete() { # $1=行: DELETE FROM sys_menu WHERE id IN (n, n) / id = n / perms IN ('a','b')
  local line="$1" ids id
  if [[ $line =~ IN[[:space:]]*\(([0-9][0-9,[:space:]]*)\) ]]; then
    IFS=',' read -ra ids <<<"${BASH_REMATCH[1]}"
    for id in "${ids[@]}"; do
      id="$(trim "$id")"
      if [ -n "$id" ]; then map_unset "$id"; fi
    done
  elif [[ $line =~ id[[:space:]]*=[[:space:]]*([0-9]+) ]]; then
    map_unset "${BASH_REMATCH[1]}"
  elif [[ $line =~ DELETE[[:space:]]+FROM[[:space:]]+sys_menu[[:space:]]+WHERE[[:space:]]+perms[[:space:]]+IN ]]; then
    # 按-perms 扣减 (V212 退役迁移形态, 2026-11-04): 免 id 行不在模型天然 no-op,
    # 显式 id 行按 perms 值反向匹配扣减 (模型是 id→perms, 值在行字面里出现即删)
    local name k
    for name in $(compgen -A variable | grep '^DIR_ID_PERMS_' || true); do
      k="${!name}"
      if [[ $line == *"'$k'"* ]]; then unset "$name"; fi
    done
  else
    die "解析器不支持的 DELETE FROM sys_menu 语句: $line"
  fi
}

scan_file() { # $1=sql 文件 → 累积进 DIR_ID_PERMS
  local in_insert=0 line id perms
  local re_perms="'(grp|menu|page|act):[^']*'"
  while IFS= read -r line; do
    # 整行注释跳过(VALUES 块内有 `…;` 结尾的注释行, 不能当语句收尾)
    if [[ $line =~ ^[[:space:]]*-- ]]; then continue; fi
    if [ "$in_insert" -eq 0 ]; then
      if [[ $line =~ INSERT\ INTO\ sys_menu[[:space:]]*\( ]]; then
        in_insert=1
      elif [[ $line == *"DELETE FROM sys_menu"* ]]; then
        parse_delete "$line"
      elif [[ $line == *"UPDATE sys_menu"* && $line == *"perms"* ]]; then
        die "解析器不支持的语句($1): UPDATE sys_menu 动 perms — 请扩展本脚本再跑"
      fi
    else
      if [[ $line =~ ^[[:space:]]*\(([0-9]+)[[:space:]]*, ]]; then
        id="${BASH_REMATCH[1]}"
        if [[ $line =~ $re_perms ]]; then # 内联原 dir_perms_of 正则 (免逐行命令替换子 shell)
          perms="${BASH_REMATCH[0]//\'}"
          map_set "$id" "$perms"
        fi
      fi
      if [[ $line == *";"* ]]; then in_insert=0; fi
    fi
  done <"$1"
}

terminal_set() { # echo: 当前 map 的 perms 值排序去重
  map_values | sort -u
}

reset_map() { map_reset; }

seed_set() {
  reset_map; scan_file "$SEED"; terminal_set
}
mig_set() {
  reset_map
  local f
  # 预筛: 只有含 sys_menu 的迁移才需逐行解析 (其余文件不进 bash 行循环, 显著提速 ——
  # Windows/MSYS 下逐文件 spawn 278 次 grep 太贵, 合并成一次 grep -l; 逐行已在 scan_file 内联正则省子 shell)。
  while IFS= read -r f; do scan_file "$f"; done < <(
    grep -lF 'sys_menu' "$MIGDIR"/V*__*.sql 2>/dev/null | sort -V
  )
  terminal_set
}

# diff 两有序集: $1=labelA $2=labelA集 $3=labelB $4=labelB集 → 不等打印差异 exit 1
diff_sorted() {
  local only_a only_b
  only_a="$(comm -23 <(printf '%s' "$2") <(printf '%s' "$4") || true)"
  only_b="$(comm -13 <(printf '%s' "$2") <(printf '%s' "$4") || true)"
  if [ -z "$only_a" ] && [ -z "$only_b" ]; then return 0; fi
  if [ -n "$only_a" ]; then
    echo "  仅 $1 有:"; printf '%s\n' "$only_a" | sed 's/^/    /'
  fi
  if [ -n "$only_b" ]; then
    echo "  仅 $3 有:"; printf '%s\n' "$only_b" | sed 's/^/    /'
  fi
  return 1
}

check_against_expected() { # stdin = 库键集(每行一个)，与迁移终态比对
  local expected actual
  expected="$(mig_set)"
  actual="$(sort -u)"
  if diff_sorted "仓内终态" "$expected" "库" "$actual"; then
    echo "  ✓ 目录键集一致 ($(printf '%s' "$expected" | grep -c .) 键)"
    return 0
  fi
  echo "  ✘ 库目录键集 ≠ 仓内期望终态 (缺=仓有库无, 多=库有仓无)" >&2
  return 1
}

# 断环豁免(只减不增): SysadminConstants.ADMIN_EXTRA_CAN 里 6 个目录外抓包键——admin 的 can
# 补键属合法目录外键，出现在载体里不算断环。其余 ADMIN_EXTRA_CAN 键已随目录行入目录，不豁免。
EXEMPT_BROKEN_KEYS=("acct.subject" "acct.voucher" "acct.audit" "acct.close" "rd.close" "rd.cost")
is_exempt() {
  local k
  for k in "${EXEMPT_BROKEN_KEYS[@]}"; do
    if [ "$1" = "$k" ]; then return 0; fi
  done
  return 1
}

db_mode() {
  local psql
  # 连接缺省链: 环境变量 > 旧写死值兜底
  local d_host="${OA_PG_HOST:-127.0.0.1}"
  local d_port="${OA_PG_PORT:-15432}"
  local d_db="${OA_PG_DB:-oa_copy}"
  local d_user="${OA_PG_USER:-oa}"
  if [ -n "${OA_PSQL:-}" ]; then
    psql="$OA_PSQL"
  else
    command -v psql >/dev/null 2>&1 || die "本机无 psql: 设 OA_PSQL 覆盖整条命令 后重试"
    [ -n "${OA_PG_PASSWORD:-}" ] || die "缺 OA_PG_PASSWORD (口令不进仓库, 从你自己的环境传)"
    export PGPASSWORD="$OA_PG_PASSWORD"
    psql="psql -v ON_ERROR_STOP=1 -h $d_host -p $d_port -U $d_user -d $d_db"
  fi
  echo "===== reconcile-perm-dir --db ====="

  echo "① 库目录键 vs 仓内期望终态"
  local keys rc1=0 rc2=0
  keys="$($psql -At -c "SELECT perms FROM sys_menu WHERE deleted = false AND perms ~ '^(grp|menu|page|act):'")" \
    || die "库查询失败(sys_menu)"
  printf '%s\n' "$keys" | check_against_expected || rc1=1
  if [ "$rc1" -eq 1 ]; then
    echo "  ✘ 查①漂移: 缺键核对迁移是否全部执行 (V78/V79 补欠), 多键核对运行期手改/回退" >&2
  fi

  echo "② 断环: 角色载体有、目录无"
  local rows bid pts key broken=0 dirkeys
  dirkeys="$(mig_set | sort -u)"
  rows="$($psql -At -F '|' -c "SELECT f.biz_id, f.data->'points' FROM sys_field_data f JOIN sys_role r ON r.id = f.biz_id WHERE f.biz_object = 'sysadmin.role' AND r.deleted = false ORDER BY f.biz_id")" \
    || die "库查询失败(sys_field_data)"
  if [ -z "$rows" ]; then echo "  (无载体行, 跳过)"; return 0; fi
  while IFS='|' read -r bid pts; do
    [ -n "$bid" ] || continue
    # jsonb 数组文本 ["a", "b"] → 逐键 (键属 act:/menu:/page: 单词, 无空格逗号, 截断安全)
    while IFS= read -r key; do
      key="$(trim "$key")"
      [ -n "$key" ] || continue
      if ! printf '%s\n' "$dirkeys" | grep -Fxq -- "$key" && ! is_exempt "$key"; then
        echo "  ✘ 角色 $bid: 载体键不在目录 → $key"
        broken=1
      fi
    done < <(sed 's/^\[//; s/\]$//; s/"//g' <<<"$pts" | tr ',' '\n')
  done <<<"$rows"
  if [ "$broken" -eq 0 ]; then
    echo "  ✓ 断环为零"
  else
    echo "  ✘ 存在断环: 载体有目录无的键, 保存角色会报 SYS-0105 / UI 静默剥 —— 补目录行(migration+seed 双写)或摘授权" >&2
    rc2=1
  fi
  return $((rc1 + rc2))
}

static_mode() {
  [ -f "$SEED" ] || die "seed 文件不存在: $SEED"
  [ -d "$MIGDIR" ] || die "迁移目录不存在: $MIGDIR"
  local ss ms
  ss="$(seed_set)"
  ms="$(mig_set)"
  local sn mn
  sn="$(printf '%s' "$ss" | grep -c . || true)"; mn="$(printf '%s' "$ms" | grep -c . || true)"
  if diff_sorted "seed §3" "$ss" "迁移终态" "$ms"; then
    echo "✓ 权限目录双写一致: seed §3 = 迁移终态 = $sn 键"
    return 0
  fi
  echo "✘ 权限目录双写漂移: seed §3 ($sn 键) ≠ 迁移终态 ($mn 键) —— 目录行必须 migration+seed 同批双写" >&2
  return 1
}

selftest() {
  local pass=0 fail_all=0 self
  TMPDIR_SELF=""  # 全局: EXIT trap 要用
  self="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/$(basename "${BASH_SOURCE[0]}")"
  tmp="$(mktemp -d)"; TMPDIR_SELF="$tmp"
  trap 'rm -rf "$TMPDIR_SELF"' EXIT
  mkdir -p "$tmp/mig"
  cat >"$tmp/seed.sql" <<'EOF'
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1000, 0, '主业务', 0, '', 'G1', 'grp:G1', 'grid', 10, 0, 0),
    (1001, 1000, '客户', 1, 'customers', 'M02', 'menu:customers', 'users', 30, 0, 0)
ON CONFLICT (id) DO UPDATE SET perms = EXCLUDED.perms;
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1002, 1001, '新建客户', 2, NULL, NULL, 'act:customer.edit', 0, 1, 0);
EOF
  cat >"$tmp/mig/V899__a.sql" <<'EOF'
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
VALUES
    (100, 0, '系统管理', 0, '/system', NULL, NULL, 10, 0, 0),
    (110, 100, '用户管理', 1, '/system/user', 'system/user/index', 'system:user:list', 10, 0, 0),
    (1000, 0, '主业务', 0, '', 'G1', 'grp:G1', 10, 0, 0),
    (1001, 1000, '客户', 1, 'customers', 'M02', 'menu:customers', 30, 0, 0),
    (1002, 1001, '新建客户', 2, NULL, NULL, 'act:customer.edit', 0, 1, 0),
    (1003, 1001, '临时点', 2, NULL, NULL, 'act:demo.tmp', 0, 1, 0);
EOF
  cat >"$tmp/mig/V900__b.sql" <<'EOF'
DELETE FROM sys_menu WHERE id IN (1003);
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1002, 1001, '新建客户（改名）', 2, NULL, NULL, 'act:customer.edit', NULL, 0, 1, 0)
ON CONFLICT (id) DO NOTHING;
EOF
  expect() { # $1=说明 $2=期望码 其余=命令
    local desc="$1" want="$2" got=0
    shift 2
    "$@" >/dev/null 2>&1 || got=$?
    if [ "$got" -eq "$want" ]; then
      echo "  ✓ $desc"; pass=$((pass+1))
    else
      echo "  ✘ $desc: 期望 exit $want 实际 $got"
      fail_all=1
    fi
  }
  # 期望键集只喂三个目录键: 若依键混进期望集 / act:demo.tmp 未被 DELETE 扣减 → 都会翻红
  printf 'grp:G1\nmenu:customers\nact:customer.edit\n' | \
    expect "check-stdin 等集(老式+OVERRIDING INSERT, 若依键排除, DELETE 扣减)" 0 \
      bash "$self" --seed "$tmp/seed.sql" --migrations "$tmp/mig" --check-stdin
  expect "静态: 迁移目录整体与 seed 等集" 0 \
    bash "$self" --seed "$tmp/seed.sql" --migrations "$tmp/mig" </dev/null
  cat >>"$tmp/mig/V900__b.sql" <<'EOF'
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1004, 1001, '多余点', 2, NULL, NULL, 'act:demo.extra', NULL, 0, 1, 0)
ON CONFLICT (id) DO NOTHING;
EOF
  expect "静态: seed 有迁移无 → exit 1" 1 \
    bash "$self" --seed "$tmp/seed.sql" --migrations "$tmp/mig" </dev/null
  printf 'grp:G1\nmenu:customers\n' | \
    expect "check-stdin: 缺键 → 1" 1 \
      bash "$self" --seed "$tmp/seed.sql" --migrations "$tmp/mig" --check-stdin
  printf 'grp:G1\nmenu:customers\nact:customer.edit\nact:demo.extra\nact:rogue\n' | \
    expect "check-stdin: 多键 → 1" 1 \
      bash "$self" --seed "$tmp/seed.sql" --migrations "$tmp/mig" --check-stdin
  printf "DELETE FROM sys_menu WHERE perms IN ('act:demo.extra');\n" >"$tmp/mig/V901__p.sql"
  expect "静态: 按-perms DELETE 扣减显式 id 行 (V212 退役迁移形态)" 0 \
    bash "$self" --seed "$tmp/seed.sql" --migrations "$tmp/mig" </dev/null
  printf 'UPDATE sys_menu SET perms = %s\n' "'act:rogue'" >"$tmp/mig/V902__u.sql"
  expect "解析器卫兵: UPDATE sys_menu 动 perms → 报错 exit 2" 2 \
    bash "$self" --seed "$tmp/seed.sql" --migrations "$tmp/mig" </dev/null
  if [ "$fail_all" -eq 0 ]; then
    echo "selftest 通过 ($pass 例)"; return 0
  fi
  echo "selftest 有失败例" >&2
  return 1
}

case "$MODE" in
  static)   static_mode ;;
  stdin)    check_against_expected ;;
  db)       db_mode ;;
  selftest) selftest ;;
esac
