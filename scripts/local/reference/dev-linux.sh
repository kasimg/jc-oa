#!/usr/bin/env bash
# scripts/local/reference/dev-linux.sh — Linux 语义 dev 实现【参考实现, 非规范】
#
# 定位 (团队协作分层, 2026-11-02): 仓库只维护规则与调度器; 各平台实现放
# scripts/local/<OA_PLATFORM>/dev.sh (不入库, setup-local.sh 从本文件脚手架),
# 使用中本地演进。语义契约 (各平台实现必须逐条满足) = docs/平台适配规则.md;
# 本文件是 Linux 语义的参考写法 —— win-wsl 可原样用, 其它平台照契约重写。
#
# 原始头注 (槽位制语义保持不变):
#   AGENTS.md 硬规则要求起环境前确认端口无主、目标库无外部连接;
#   人工确认必被忘记, 而共享 PG 上 seed SQL 抹掉过别处的数据 —— 撞库比手点上游贵。
#   · 端口被占但不是本脚本起的 = foreign, 拒绝并报 pid, 不动手
#   · start api 前本槽 dev 库有外部连接 = 拒绝并列明细 (docker exec $PG_CONTAINER)
# 任何 agent/人起停环境一律走 scripts/dev.sh 调度器, 禁止手点 npm run dev / mvn spring-boot:run。
# 拦截即 AGENTS.md 的「确认不了就停下来问用户」, 不许绕过。
#
# 槽位制 (2026-10-19): 多工作区并行实测, 每槽一套端口族 + 独立库 + 独立上传目录。
#   槽1(默认) = 旧单实例行为, 端口/库/上传目录零变化; 槽N(≥2) = 基数 + 10×(N-1)。
#   库一次性预建常驻 (oa-dev2/3 = createdb + reset-dev 灌 seed), 运行时只跑 Flyway
#   迁移, 永不建删库; 上传目录与 pidfile/log 都放机器级共享目录 —— 工作区会删, 槽不会。
# 用法 (经调度器调用, 不直接跑本文件):
#   bash scripts/dev.sh <start|stop|status|restart> <api|web|portal|all> [--slot 1-4]
#   # all = api+web; status 不带 --slot 列出全部槽
# 退出码: 0 = 清晰 (含 start 幂等「已在跑」); 1 = 拦截或失败; 2 = 用法错
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ROOT="$(cd "$ROOT/../.." && pwd)"   # 本文件在 scripts/local/reference/ 下, 仓根上两级
STATE="${XDG_STATE_HOME:-$HOME/.local/state}/jc-oa-dev"
PG_CONTAINER="${OA_PG_CONTAINER:-infra-postgres}"   # 本机 PG 容器名 (环境变量可改)
MAX_SLOTS=4
LOG_MAX=$((5 * 1024 * 1024))   # start 时超过即轮转为 .old (单代, 上限恒 2×LOG_MAX)
TERM_GRACE=10                   # stop: TERM 后等够这些秒才 KILL
API_TIMEOUT=180                 # 就绪等待: Spring + Flyway 首启慢
WEB_TIMEOUT=30

usage() {
  echo "用法: bash scripts/dev.sh <start|stop|status|restart> <api|web|portal|all> [--slot 1-$MAX_SLOTS]   # all = api+web" >&2
  exit 2
}

targets_of() { case "$1" in api|web|portal) echo "$1";; all) echo "api web";; *) return 1;; esac; }
port_of()  {  # $1 target $2 slot: 基数 + 10×(槽-1)
  local base
  case "$1" in api) base=8083;; web) base=5174;; portal) base=5175;; *) return 1;; esac
  echo $((base + 10 * ( $2 - 1 )))
}
dir_of()   { case "$1" in api) echo "$ROOT/server";; *) echo "$ROOT/web";; esac; }
timeout_of() { case "$1" in api) echo "$API_TIMEOUT";; *) echo "$WEB_TIMEOUT";; esac; }
# 启动命令指纹: 判断 pidfile 里的 pgid 还是不是我们的进程 (防 pid 复用误杀)
fp_of()    { case "$1" in api) echo 'mvn|spring-boot';; *) echo 'vite';; esac; }
pidf_of()  { echo "$STATE/slot$1-$2.pid"; }
log_of()   { echo "$STATE/slot$1-$2.log"; }

port_busy() { ss -tlnH "sport = :$1" 2>/dev/null | grep -q .; }

slot1_guard() {  # $1 slot: 槽1 = main 人工测试专用 (主工作区 + main 分支), start/stop/restart 过此闸
  (( $1 == 1 )) || return 0
  local common dir branch
  common=$(git -C "$ROOT" rev-parse --path-format=absolute --git-common-dir 2>/dev/null) || {
    echo "拦截: 槽1 无法判定主工作区 (git 不可用?), 停下问人" >&2; return 1; }
  dir=$(git -C "$ROOT" rev-parse --path-format=absolute --git-dir 2>/dev/null)
  if [[ $dir != "$common" ]]; then
    echo "拦截: 槽 1 = main 分支人工测试专用 (主工作区) — 本工作区请 --slot 2/3/4 (4 = e2e 专用)。" >&2
    return 1
  fi
  branch=$(git -C "$ROOT" branch --show-current 2>/dev/null)
  if [[ $branch != main ]]; then
    echo "拦截: 槽 1 仅限 main 分支 (主工作区当前在 [${branch:-detached}]) — 人工测试环境不跑非 main 代码。" >&2
    return 1
  fi
  return 0
}

port_pid() {  # 占口进程 pid, 看不到就返回 '?'
  local p
  p=$(ss -tlnp "sport = :$1" 2>/dev/null | grep -oE 'pid=[0-9]+' | head -1 | cut -d= -f2)
  echo "${p:-?}"
}

pgid_alive() {  # $1 pgid $2 target: pidfile 指向的进程组还活着且指纹匹配
  local pgid=${1:-}
  [[ -n $pgid && -d /proc/$pgid ]] || return 1
  [[ $pgid != $$ ]] || return 1   # 永不认自己的组 (自杀保险)
  tr '\0' ' ' </proc/"$pgid"/cmdline 2>/dev/null | grep -qE "$(fp_of "$2")"
}

owner_of() {  # $1 pgid: 进程工作目录的上级目录名 = 所属工作区名 (pidfile 在共享目录, 报主人用)
  local d
  d=$(readlink -f "/proc/$1/cwd" 2>/dev/null) || { echo '?'; return; }
  basename "$(dirname "$d")"
}

rotate_log() {  # 超过 LOG_MAX 则单代轮转: log → log.old
  local log=$1
  if [[ -f $log && $(stat -c%s "$log" 2>/dev/null || echo 0) -gt $LOG_MAX ]]; then
    mv -f "$log" "$log.old"
  fi
}

wait_ready() {  # $1 target $2 port $3 pidf: TCP 轮询就绪; 进程组提前退出立即返回
  local target=$1 port=$2 pidf=$3 pgid deadline
  pgid=$(cat "$pidf" 2>/dev/null || true)
  deadline=$((SECONDS + $(timeout_of "$target")))
  while (( SECONDS < deadline )); do
    (exec 3<>"/dev/tcp/127.0.0.1/$port") 2>/dev/null && return 0
    # 子壳 exec setsid 之前进程组尚未成形 (pgid=$! 此刻还不是组长): 组探测失败补探进程本身,
    # 防「setsid 前探测 → 误判提前退出 → 删 pidfile 留孤儿」竞态 (2026-11-10 槽 4 连续两轮实测)
    kill -0 -- -"$pgid" 2>/dev/null || kill -0 "$pgid" 2>/dev/null || return 1
    sleep 1
  done
  return 1
}

db_url() {  # 基础 jdbc URL: dev-env.local 优先, 回落 application-dev.yml 默认
  local url=""
  url=$(grep -hoE 'jdbc:postgresql://[^"[:space:]]+' "$ROOT/server/dev-env.local" 2>/dev/null | head -1)
  [[ -z $url ]] && url=$(grep -hoE 'jdbc:postgresql://[^"[:space:]]+' \
    "$ROOT/server/src/main/resources/application-dev.yml" 2>/dev/null | head -1)
  [[ -n $url ]] || { echo "拦截: dev 库 URL 解析失败 (dev-env.local 与 application-dev.yml 均无 jdbc:postgresql://), 停下问人" >&2; return 1; }
  echo "$url"
}

db_check() {  # $1 slot $2 base_url: start api 前置, 本槽库有外部连接即拒绝 (AGENTS.md 硬规则的机器执行)
  local slot=$1 url=$2 db rows
  if (( slot == 1 )); then
    db=${url##*/}; db=${db%%\?*}; db=${db%\}}
  else
    db="oa-dev$slot"   # 槽≥2 库名固定, host/port 仍取基础 URL
  fi
  [[ -n $db ]] || { echo "拦截: 槽$slot 库名解析失败, 停下问人" >&2; return 1; }
  # 必须以 infra (容器内 superuser) 查: oa 角色看不见其它角色连接的 state/backend_start,
  # 拼出的行恒为 NULL = 检查永远放行 (2026-10-19 槽位刀实测揪出的旧洞)
  rows=$(docker exec "$PG_CONTAINER" psql -U infra -d postgres -tAc \
    "select usename||' | '||coalesce(client_addr::text,'local')||' | '||state||' | '||backend_start
       from pg_stat_activity where datname='$db' and pid<>pg_backend_pid()") || {
    echo "拦截: 撞库检查不可用 (docker exec $PG_CONTAINER 失败), 按 AGENTS.md 停下问人, 不盲起" >&2
    return 1
  }
  if [[ -n ${rows//[[:space:]]/} ]]; then
    {
      echo "拦截: 槽$slot dev 库 [$db] 已有外部连接 (AGENTS.md 硬规则), 拒绝启动。"
      echo "连接明细 (user | addr | state | since):"
      echo "$rows"
      echo "确认连接无主并清理后, 重试 start api --slot $slot。"
    } >&2
    return 1
  fi
  return 0
}

start_one() {
  local slot=$1 target=$2 port log pidf pgid url
  port=$(port_of "$target" "$slot"); log=$(log_of "$slot" "$target"); pidf=$(pidf_of "$slot" "$target")
  mkdir -p "$STATE"

  if [[ -f $pidf ]]; then
    pgid=$(cat "$pidf" 2>/dev/null || true)
    if pgid_alive "$pgid" "$target"; then
      echo "$target: 已在跑 (槽$slot, pgid=$pgid, port=$port, 启于工作区 $(owner_of "$pgid" "$target")) — 幂等跳过; 要换代码先 stop --slot $slot"
      return 0
    fi
    rm -f "$pidf"   # 过期 pidfile
  fi

  if port_busy "$port"; then
    echo "拦截: port=$port 已被外来进程占用 (pid=$(port_pid "$port")), 不是 scripts/dev.sh 起的 — 按 AGENTS.md 停下问人, 不动手。" >&2
    return 1
  fi

  if [[ $target == api ]]; then
    url=$(db_url) || return 1
    db_check "$slot" "$url" || return 1
  fi

  rotate_log "$log"
  echo "=== start slot$slot $(date '+%F %T') ===" >>"$log"
  (
    cd "$(dir_of "$target")" || exit 1
    case "$target" in
      api)
        export SERVER_PORT="$port"
        if (( slot != 1 )); then
          # 槽≥2: 连接串换本槽库名 (凭据/用户名仍走 dev-env.local), 上传目录分槽
          export OA_DB_URL="${url%/*}/oa-dev$slot"
          export OA_UPLOAD_DIR="$STATE/uploads-slot$slot"
          mkdir -p "$OA_UPLOAD_DIR"
        fi
        exec setsid mvn spring-boot:run >>"$log" 2>&1 </dev/null ;;
      web)
        export VITE_PROXY_TARGET="http://127.0.0.1:$(port_of api "$slot")"
        exec setsid ./node_modules/.bin/vite --strictPort --host --port "$port" >>"$log" 2>&1 </dev/null ;;
      portal)
        export VITE_PROXY_TARGET="http://127.0.0.1:$(port_of api "$slot")"
        exec setsid ./node_modules/.bin/vite --strictPort --config vite.portal.config.ts --port "$port" >>"$log" 2>&1 </dev/null ;;
    esac
  ) &
  pgid=$!
  echo "$pgid" >"$pidf"

  if wait_ready "$target" "$port" "$pidf"; then
    echo "$target: 就绪 — http://127.0.0.1:$port (槽$slot, pgid=$pgid, log=$log)"
    return 0
  fi
  if kill -0 -- -"$pgid" 2>/dev/null || kill -0 "$pgid" 2>/dev/null; then
    echo "失败: $target 超时未就绪 (槽$slot, port=$port), 进程保留 (pgid=$pgid) 供排查, 日志尾部:" >&2
  else
    echo "失败: $target 进程提前退出 (槽$slot, port=$port), 日志尾部:" >&2
    rm -f "$pidf"
  fi
  tail -n 30 "$log" >&2
  return 1
}

stop_one() {
  local slot=$1 target=$2 port pidf pgid i
  port=$(port_of "$target" "$slot"); pidf=$(pidf_of "$slot" "$target")
  if [[ -f $pidf ]]; then
    pgid=$(cat "$pidf" 2>/dev/null || true)
    if pgid_alive "$pgid" "$target"; then
      echo "$target: TERM 进程组 pgid=$pgid (槽$slot) …"
      kill -TERM -- -"$pgid" 2>/dev/null
      i=0
      while (( i < TERM_GRACE * 2 )) && kill -0 -- -"$pgid" 2>/dev/null; do
        sleep 0.5; i=$((i + 1))
      done
      if kill -0 -- -"$pgid" 2>/dev/null; then
        echo "$target: TERM 后 ${TERM_GRACE}s 仍存活, KILL"
        kill -KILL -- -"$pgid" 2>/dev/null
        sleep 1
      fi
      if kill -0 -- -"$pgid" 2>/dev/null; then
        echo "警告: $target 进程组 KILL 后仍见存活, 人工核查 pgid=$pgid" >&2
      else
        echo "$target: 已停止 (槽$slot, port=$port)"
      fi
    else
      echo "$target: pidfile 过期 (pgid=$pgid 已非本脚本进程), 清掉"
    fi
    rm -f "$pidf"
  else
    echo "$target: 无 pidfile (本脚本未起过; pidfile 在 $STATE, 换工作区也能停)"
  fi
  if port_busy "$port"; then
    echo "注意: port=$port 仍被外来进程占用 (pid=$(port_pid "$port")) — 不是本脚本起的, 不动手, 问人。" >&2
    return 1
  fi
  return 0
}

status_one() {  # $1 slot $2 target: 打一行; 返回 1 = foreign
  local slot=$1 target=$2 port pidf pgid state id_str
  port=$(port_of "$target" "$slot"); pidf=$(pidf_of "$slot" "$target")
  pgid=$(cat "$pidf" 2>/dev/null || true)
  if pgid_alive "$pgid" "$target"; then
    state=running; id_str="pgid=$pgid @$(owner_of "$pgid" "$target")"
  elif port_busy "$port"; then
    state=FOREIGN; id_str="pid=$(port_pid "$port")"
  else
    [[ -f $pidf ]] && rm -f "$pidf"   # 过期清理
    state=stopped; id_str="-"
  fi
  printf '%-6s %-7s %-8s %-22s port=%-5s log=%s\n' "slot$slot" "$target" "$state" "$id_str" "$port" "$(log_of "$slot" "$target")"
  [[ $state == FOREIGN ]]
}

main() {
  (( $# >= 2 && $# <= 4 )) || usage
  local cmd=$1 ts=$2 slot=1 slot_set=0
  shift 2
  if (( $# )); then
    [[ $1 == --slot && $# == 2 ]] || usage
    slot=$2; slot_set=1
    [[ $slot =~ ^[0-9]+$ ]] && (( slot >= 1 && slot <= MAX_SLOTS )) || {
      echo "拦截: --slot 须为 1-$MAX_SLOTS 整数, 得到 [$slot]" >&2; exit 2; }
  fi
  local targets t s rc=0
  targets=$(targets_of "$ts") || usage
  case "$cmd" in
    start|stop|restart) slot1_guard "$slot" || exit 1 ;;
  esac
  case "$cmd" in
    start)   for t in $targets; do start_one "$slot" "$t" || rc=1; done ;;
    stop)    for t in $targets; do stop_one  "$slot" "$t" || rc=1; done ;;
    restart) for t in $targets; do stop_one  "$slot" "$t"; start_one "$slot" "$t" || rc=1; done ;;
    status)  printf '%-6s %-7s %-8s %-22s %-10s %s\n' SLOT TARGET STATE ID PORT LOG
             for s in $( (( slot_set )) && echo "$slot" || seq 1 "$MAX_SLOTS" ); do
               for t in $targets; do status_one "$s" "$t" || rc=1; done
             done ;;
    *) usage ;;
  esac
  exit "$rc"
}

main "$@"
