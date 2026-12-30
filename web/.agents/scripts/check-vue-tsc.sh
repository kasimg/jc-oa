#!/usr/bin/env bash
# check-vue-tsc.sh — vue-tsc 主档（src/portal）
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # web/
cd "$ROOT"
# --incremental: 同 worktree 二次起 13s→4s；tsbuildinfo 放 node_modules/.cache（worktree 删即清）
mkdir -p node_modules/.cache/vue-tsc
exec pnpm exec vue-tsc --noEmit --incremental --tsBuildInfoFile node_modules/.cache/vue-tsc/main.tsbuildinfo
