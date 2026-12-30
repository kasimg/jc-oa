#!/usr/bin/env bash
# check-eslint.sh — ESLint 0 warning 快门禁
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # web/
cd "$ROOT"
# --cache: 同 worktree 二次起 10s→0.8s；缓存放 node_modules/.cache（worktree 删即清）
exec pnpm exec eslint --cache --cache-location node_modules/.cache/eslint/.eslintcache --max-warnings 0 .
