#!/usr/bin/env bash
# check-integration.sh — 真 PG 集成测试（mvn verify，无容器，每 JVM 临时库）
# 独立执行体：harness 规则 server.full.integration（server/verify.sh 已薄转发编排器，不再直调本脚本）。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # server/

# 本机凭据 (口令不入库, 见 dev-env.local): 存在即自动加载，调用方显式传入的 OA_TEST_PG_* 优先
_ov_host="${OA_TEST_PG_HOST-}"
_ov_port="${OA_TEST_PG_PORT-}"
_ov_user="${OA_TEST_PG_USER-}"
_ov_pass="${OA_TEST_PG_PASSWORD-}"
if [ -f "$ROOT/dev-env.local" ]; then
  set -a; . "$ROOT/dev-env.local"; set +a
fi
[ -n "$_ov_host" ] && export OA_TEST_PG_HOST="$_ov_host"
[ -n "$_ov_port" ] && export OA_TEST_PG_PORT="$_ov_port"
[ -n "$_ov_user" ] && export OA_TEST_PG_USER="$_ov_user"
[ -n "$_ov_pass" ] && export OA_TEST_PG_PASSWORD="$_ov_pass"

# 隧道闸 (2026-12-21 full 提速刀): 非本机测试库 = 经隧道/远程跑全量集成（Mac 实测 25~40 分钟，
# 且只跑一半就爆超时），一律拦死；本机库白名单直接放行，Mac 手动排障显式设 OA_ALLOW_TUNNEL=1。
host="${OA_TEST_PG_HOST:-127.0.0.1}"
case "$host" in
  127.0.0.1|localhost|::1) ;;
  *)
    if [ "${OA_ALLOW_TUNNEL:-0}" != "1" ]; then
      echo "❌ 测试库 $host 非本机地址（隧道跑全量集成耗时 30+ 分钟）: 本机库把 dev-env.local 的 OA_TEST_PG_HOST 改回 127.0.0.1；" >&2
      echo "   Mac 手动 full-gate 排障确要经隧道跑时显式设 OA_ALLOW_TUNNEL=1（见 skill full-gate Mac 段）。" >&2
      exit 1
    fi
    ;;
esac

# JDK21 定位单源 (PATH java 与 mvn 实际 JDK 可能不同版本): 见 jdk21-env.sh 头注
. "$(dirname "${BASH_SOURCE[0]}")/jdk21-env.sh"

# 测试库 fail-fast 探针 (库路由: 本机 docker infra-postgres:15432, 角色 oa_test, 凭据 dev-env.local)
port="${OA_TEST_PG_PORT:-15432}"
if ! (echo > "/dev/tcp/$host/$port") 2>/dev/null; then
  echo "❌ 测试库 $host:$port 不可达 (mvn verify 依赖它; 查本机 docker infra-postgres 容器与 dev-env.local 的 OA_TEST_PG_* )" >&2
  exit 1
fi

cd "$ROOT"
# repackage 跳过 (finish 提速刀2 2026-10-29): gate 链无人消费 fat jar (部署走 spring-boot:run/package),
# 每次 verify 白打 ~百 MB 包; 出包路径不受影响, 只关 verify 这条门禁链。
# 13 个 ArchUnit/纪律类已由 fast 快闸 (check-java.sh, server.fast.checkstyle-archunit) 跑过，
# 单源名单在 harness/lib/fast-arch-tests.json，full 排除免重复。
ARCH_EXCLUDE="$(node -e 'const list=JSON.parse(require("fs").readFileSync(process.argv[1],"utf8"));process.stdout.write(list.map(n=>"!"+n).join(","));' "$ROOT/../harness/lib/fast-arch-tests.json")"

# 自适应并发 fork 数 (2026-12-29 full 提速刀):
# 模板库秒建 + synchronous_commit=off + BCrypt(4) + 每 fork 3 连接后，单 fork 内存/CPU/IO 均大幅下降；
# 缺省按 CPU 核数与当前可用内存动态取值（预留 4G 给系统/PG/常驻服务，每 fork 估 1.5G，上限 8，下限 1），
# 允许 OA_TEST_FORKS=<N> 显式覆盖。
resolve_forks() {
  if [ -n "${OA_TEST_FORKS:-}" ]; then
    echo "$OA_TEST_FORKS"
    return
  fi
  local cpus avail_mb cpu_cap mem_cap forks
  if command -v nproc >/dev/null 2>&1; then
    cpus="$(nproc)"
  else
    cpus="$(sysctl -n hw.ncpu 2>/dev/null || echo 2)"
  fi
  if [ -r /proc/meminfo ]; then
    avail_mb="$(awk '/^MemAvailable:/{printf "%d", $2/1024}' /proc/meminfo)"
  else
    avail_mb="8192"
  fi
  cpu_cap=$(( cpus / 2 ))
  [ "$cpu_cap" -lt 1 ] && cpu_cap=1
  [ "$cpu_cap" -gt 8 ] && cpu_cap=8
  if [ "$avail_mb" -gt 5500 ]; then
    mem_cap=$(( (avail_mb - 4096) / 1500 ))
  else
    mem_cap=1
  fi
  [ "$mem_cap" -lt 1 ] && mem_cap=1
  forks="$cpu_cap"
  [ "$mem_cap" -lt "$forks" ] && forks="$mem_cap"
  # 共享 infra-postgres 容器内存保险丝: 若目标仍是默认 15432 且容器内存限额 < 1.5G (如 512MiB),
  # 自动限流到 2 fork 防把 dev 库打 OOM; 切独立 tmpfs 测试库或扩容 PG 内存后自动释放全速并发
  if [ "$port" = "15432" ] && command -v docker >/dev/null 2>&1; then
    local pg_mem
    pg_mem="$(docker inspect infra-postgres --format '{{.HostConfig.Memory}}' 2>/dev/null || echo 0)"
    if [ "${pg_mem:-0}" -gt 0 ] && [ "$pg_mem" -lt 1610612736 ] && [ "$forks" -gt 2 ]; then
      echo "  [check-integration] ⚠ infra-postgres 内存限额仅 $((pg_mem / 1048576))MiB (<1.5G)，自动限流 forkCount=2 防 OOM（切独立测试 PG 或扩容容器内存后自动提至 ${forks} fork）" >&2
      forks=2
    fi
  fi
  # 少量测试类时按类数收窄，避免空起多余 fork
  if [ -n "${OA_TEST_PATTERN:-}" ]; then
    local class_count
    class_count="$(printf '%s' "$OA_TEST_PATTERN" | awk -F',' '{print NF}')"
    [ "$class_count" -lt "$forks" ] && forks="$class_count"
  fi
  [ "$forks" -lt 1 ] && forks=1
  echo "$forks"
}

FORKS="$(resolve_forks)"
echo "  [check-integration] forkCount=${FORKS}"

# 跳过无变更重复全量 test-compile (Lombok+MapStruct 增量编译每次空耗 ~15s):
# 当 target/test-classes 与 stamp 存在且 pom.xml / src/ 下无更新文件时，直跑 surefire:test；
# 首次或源码有变更时跑 test-compile surefire:test (-Denforcer.skip=true, enforcer 已由 fast 闸守护)。
STAMP="$ROOT/target/.oa-test-compile.stamp"
NEED_COMPILE=1
if [ -d "$ROOT/target/classes" ] && [ -d "$ROOT/target/test-classes" ] && [ -f "$STAMP" ]; then
  if [ ! "$ROOT/pom.xml" -nt "$STAMP" ] && [ -z "$(find "$ROOT/src" -type f -newer "$STAMP" -print -quit 2>/dev/null)" ]; then
    NEED_COMPILE=0
  fi
fi

if [ "$NEED_COMPILE" -eq 1 ]; then
  mvn -q test-compile -Denforcer.skip=true || exit $?
  touch "$STAMP"
fi

# 多 fork 并发 JVM 防抖动参数 (仅 full 集成链路用, 不影响 fast ArchUnit 的大堆+C2)
FORK_ARGLINE="-Xmx768m -XX:ActiveProcessorCount=2 -XX:+UseParallelGC -XX:ParallelGCThreads=2 -XX:CICompilerCount=2 -XX:TieredStopAtLevel=1"
MVN_ARGS=(-q surefire:test "-DforkCount=${FORKS}" "-DargLine=${FORK_ARGLINE}")
if [ -n "${OA_TEST_PATTERN:-}" ]; then
  MVN_ARGS+=("-Dtest=${OA_TEST_PATTERN}" "-DfailIfNoTests=false")
else
  MVN_ARGS+=("-Dtest=${ARCH_EXCLUDE}")
fi
if [ -n "${OA_TEST_GROUPS:-}" ]; then
  MVN_ARGS+=("-Dgroups=${OA_TEST_GROUPS}")
fi
if [ -n "${OA_EXCLUDED_GROUPS:-}" ]; then
  MVN_ARGS+=("-DexcludedGroups=${OA_EXCLUDED_GROUPS}")
fi

exec mvn "${MVN_ARGS[@]}"
