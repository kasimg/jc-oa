#!/usr/bin/env bash
# check-vue-tsc-tests.sh — vue-tsc 测试专用档
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # web/
cd "$ROOT"
# --incremental: 同 worktree 二次起 ~11s→~3s；tsbuildinfo 放 node_modules/.cache（worktree 删即清）
mkdir -p node_modules/.cache/vue-tsc
exec pnpm exec vue-tsc --noEmit -p tsconfig.tests.json --incremental --tsBuildInfoFile node_modules/.cache/vue-tsc/tests.tsbuildinfo
