#!/usr/bin/env bash
# scripts/dev.sh — 环境启停调度器（团队协作分层, 2026-11-02）
#
# 仓库只维护规则与调度; 平台实现在 scripts/local/<OA_PLATFORM>/dev.sh
# 语义契约（各平台实现必须逐条满足）: docs/平台适配规则.md
# Linux 参考实现: scripts/local/reference/dev-linux.sh（win-wsl 可原样用）
#
# 用法不变:
#   bash scripts/dev.sh <start|stop|status|restart> <api|web|portal|all> [--slot 1-4]
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

PLATFORM="${OA_PLATFORM:-}"
[[ -n $PLATFORM ]] || {
  echo "✘ 缺环境变量 OA_PLATFORM — 请设置（可选: linux|mac|win-wsl|win-native）" >&2
  exit 2
}
IMPL="$ROOT/scripts/local/$PLATFORM/dev.sh"
if [[ ! -f $IMPL ]]; then
  echo "✘ 本平台 ($PLATFORM) 无 dev 实现: scripts/local/$PLATFORM/dev.sh" >&2
  echo "  实现规范: docs/平台适配规则.md" >&2
  exit 2
fi
# 起前端前按需懒装 web 依赖（新工作树 post-checkout 不再急切装；锁文件更新也刷新）
case "${1:-}:${2:-}" in
  start:web|start:portal|start:all|restart:web|restart:portal|restart:all)
    if [[ ! -d $ROOT/web/node_modules || $ROOT/web/pnpm-lock.yaml -nt $ROOT/web/node_modules ]]; then
      echo "=== web 依赖缺失或过期，pnpm install ... ==="
      (cd "$ROOT/web" && pnpm install) || { echo "✘ web 依赖安装失败" >&2; exit 1; }
      touch "$ROOT/web/node_modules"
    fi
    ;;
esac
exec bash "$IMPL" "$@"
