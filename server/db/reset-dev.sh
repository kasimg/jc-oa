#!/usr/bin/env bash
# db/reset-dev.sh — 把目标库业务数据还原成 seed 初始态 (幂等 seed 重放)
#
# 存在的理由 (照 SRC package.json "reset-dev" 纪律): 冒烟与验收会在库里留痕
# (结算申请、推进留痕、账号改动…), 不重置就跑, 结果随跑的次数漂移;
# 跑前重置一次, 同一脚本两次结果才可比。
#
# 数据在 SQL 不在 jar (分析 S10 反面对照: 原站把 seed-demo.json 内嵌 jar,
# 重置机制一旦建立在 jar 里, 数据与代码就再也分不开)。本仓 seed 全部落
# db/seed/*.sql 由本脚本按依赖序重放, 库结构仍由 Flyway 迁移负责 ——
# 前置: 目标库已由应用首启完成 Flyway (seed 灌的是 migration 建好的表)。
#
# **登记制**: 新增 db/seed/*.sql 必须登记进下面 SEEDS 数组 (按依赖序),
# 否则复位会漏灌。每个 seed 自身幂等 (域表先 DELETE 后 INSERT / ON CONFLICT
# 重放), 本脚本不额外 truncate —— 幂等责任在 seed 文件, 脚本只管顺序。
#
# ⚠ 角色权限的语义 (甲方「加了权限之后还是不生效」的一半成因, 2026-09-29 查实):
#   角色权限点的**事实源**是 db/seed/auth.sql §4 的 sys_field_data 载体
#   (biz_object='sysadmin.role') 与 migration (缺的那一格由 V33 的数据值 UPDATE 补既有库)。
#   「系统管理 → 角色维护」页上勾出来的授权只是**运行期临时覆盖** —— 本脚本重放 seed 时
#   §4 走 ON CONFLICT DO UPDATE SET data = EXCLUDED.data, 覆盖写回 seed 原值,
#   于是 UI 里加的授权当场回滚。这是**裁定的行为, 不是缺陷, 本轮不改**。
#   要永久改权限: 改 seed 的那一行 + 同批在 V33 补等价数据值 UPDATE (两者不同步视为未完成),
#   然后 db/reset-dev.sh 复位让既有库吃到新 seed。拿 UI 授权当验收证据 = 假通过。
#
# 用法:
#   db/reset-dev.sh                          # 复位默认 dev 库 (127.0.0.1:15432/oa_copy)
#   OA_PG_HOST=127.0.0.1 OA_PG_PORT=15499 OA_PG_DB=oa_copy \
#   OA_PG_USER=oa OA_PG_PASSWORD=oa db/reset-dev.sh   # 指向临时库
#
# 环境变量:
#   OA_PG_HOST/PORT/DB/USER  连接五元 (缺省 = dev 库)
#   OA_PG_PASSWORD           必填, 不进仓库
#   OA_PSQL                  覆盖整条 psql 命令 (本机无 psql 时走 docker exec:
#                            OA_PSQL="docker exec -i <容器> psql -v ON_ERROR_STOP=1 -U oa -d oa_copy",
#                            此时 seed 文件经 stdin 进容器, 连接五元只作展示)
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

# 连接缺省链: 环境变量 > 本机回环默认值。
HOST="${OA_PG_HOST:-127.0.0.1}"
PORT="${OA_PG_PORT:-15432}"
DB="${OA_PG_DB:-oa_copy}"
USER_="${OA_PG_USER:-oa}"

# 生产机硬挡（通过 OA_FORBID_PG_HOST 登记禁止复位的远端库地址）
if [ -n "${OA_FORBID_PG_HOST:-}" ] && [ "$HOST" = "$OA_FORBID_PG_HOST" ]; then
  echo "✘ 拒绝执行: $HOST 已登记为禁止复位的线上服务器" >&2
  exit 1
fi

# 槽 1 库 oa-dev = 人工测试固定现场 (8083/5174/5175 常驻), 误复位即抹掉正在测的数据:
# 须人手输库名确认; stdin 非 tty (脚本/CI/agent 调用) 直接拒 —— 无 --yes 旁路, 要复位槽 1
# 只能人开终端。槽库 oa-dev2/3/4 与临时库不受此闸约束 (无人值守跑测照常)。
if [ "$DB" = "oa-dev" ]; then
  if [ ! -t 0 ]; then
    echo "✘ 拒绝执行: 目标库 oa-dev 是槽 1 人工测试库, 须在终端交互确认 (当前 stdin 非 tty)" >&2
    exit 1
  fi
  printf '⚠ 目标库 oa-dev 是槽 1 人工测试库, 复位将抹掉现场。请输入库名确认: ' >&2
  CONFIRM_DB=""
  read -r CONFIRM_DB || true
  if [ "$CONFIRM_DB" != "oa-dev" ]; then
    echo "✘ 未确认 (输入 \"$CONFIRM_DB\"), 已中止" >&2
    exit 1
  fi
fi

# 依赖序 (依据各 seed 头注「前置」声明):
#   auth  — 账号/权限 (ON CONFLICT 重放; settle 头注明示前置)
#   system— 系统配置域 (字典/标签/打款公司/渠道/工作流, 自清场)
#   project / customer / supplier — 档案域 (业务域单据挂它们)
#   settle(前置 project→supplier→auth) / ar(前置 project→customer) — 业务域
#   reim / flow / fin — 业务域 (fin 头注: 无前置)
#   attendance — 考勤/假期演示态 (e2e 刀: 演示假期余额, 挂迁移造的演示员工, 无前置)
SEEDS=(auth system project customer supplier base settle ar reim flow fin attendance)

if [ -n "${OA_PSQL:-}" ]; then
  PSQL_BASE="$OA_PSQL"
else
  if ! command -v psql >/dev/null 2>&1; then
    echo "✘ 本机无 psql: 设 OA_PSQL 覆盖整条命令 (docker exec 场景见文件头) 后重试" >&2
    exit 1
  fi
  if [ -z "${OA_PG_PASSWORD:-}" ]; then
    echo "✘ 缺 OA_PG_PASSWORD (口令不进仓库, 从你自己的环境传)" >&2
    exit 1
  fi
  export PGPASSWORD="$OA_PG_PASSWORD"
  PSQL_BASE="psql -v ON_ERROR_STOP=1 -h $HOST -p $PORT -U $USER_ -d $DB"
fi

echo "===== reset-dev: $USER_@$HOST:$PORT/$DB ====="

run_seed() { # run_seed <seed 文件绝对路径> — 装载一个 seed, 失败非零
  # ON_ERROR_STOP 由本脚本强制追加 (调用方的 OA_PSQL 漏传也不吞错; psql 重复 -v 后者生效)
  if [ -n "${OA_PSQL:-}" ]; then
    $PSQL_BASE -v ON_ERROR_STOP=1 -q < "$1" >/dev/null   # 容器内 psql 看不到宿主机路径, 文件走 stdin
  else
    $PSQL_BASE -q -f "$1" >/dev/null
  fi
}

fail=0
for s in "${SEEDS[@]}"; do
  f="$ROOT/db/seed/$s.sql"
  if [ ! -f "$f" ]; then
    echo "✘ 缺 seed 文件: $f (SEEDS 数组与 db/seed/ 目录不同步)" >&2
    fail=1
    break
  fi
  if ! run_seed "$f"; then
    echo "✘ $s.sql 装载失败 (ON_ERROR_STOP 已停, 库停在半途; 排查后整轮重跑)" >&2
    fail=1
    break
  fi
  echo "  ✓ $s.sql"
done

if [ "$fail" -ne 0 ]; then
  echo "===== reset-dev 失败 =====" >&2
  exit 1
fi
echo "===== reset-dev 完成 (${#SEEDS[@]} 个 seed 全部重放) ====="
