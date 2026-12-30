#!/usr/bin/env bash
# verify.sh — web 前端门禁人类入口（薄转发, 不承载规则）
#   bash web/verify.sh fast   # = node harness/verify.mjs fast --scope web（全 8 条 fast 规则, 实测 ≈60s）
#   bash web/verify.sh full   # = node harness/verify.mjs full --scope web（fast + type-aware + build）
# 门禁真值 = harness/rules/web.json（编排器按规则分流：node 直查或 .agents/scripts/ 执行体）。
# 别在本文件里手搓步骤: 从前手搓的步骤漏过检查, 人跑「全绿」= 假绿。
# 黑盒走查 (walk) 需 dev server, 不在门禁内, 手动收口:
#   bash ../scripts/dev.sh start web 后 node tests/walk.mjs (ONLY=<路径> 只走改动页; LOGIN=1 W_PASS=... 走真登录链)
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MODE="${1:-fast}"
case "$MODE" in
  fast|full) ;;
  *) echo "用法: verify.sh [fast|full]"; exit 2 ;;
esac

exec node "$ROOT/../harness/verify.mjs" "$MODE" --scope web
