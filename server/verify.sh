#!/usr/bin/env bash
# verify.sh — jc-oa server 门禁人类入口（薄转发, 不承载规则）
#   bash verify.sh fast   # = node harness/verify.mjs fast --scope server（全 8 条 fast 规则）
#   bash verify.sh full   # = node harness/verify.mjs full --scope server（fast + 真 PG 集成测试）
# 门禁真值 = harness/rules/server.json（编排器按规则分流：node 直查或 .agents/scripts/ 执行体）。
# 别在本文件里手搓步骤: 从前手搓的 6 步子集漏了 pmd-cpd 的基线卫生/validate-external/
# perm-dir-dual-write/cross-domain-sql/event-consistency 等, 人跑「全绿」而规则没跑 = 假绿。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MODE="${1:-fast}"
case "$MODE" in
  fast|full) ;;
  *) echo "用法: verify.sh [fast|full]"; exit 2 ;;
esac

exec node "$ROOT/../harness/verify.mjs" "$MODE" --scope server
