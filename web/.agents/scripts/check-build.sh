#!/usr/bin/env bash
# check-build.sh — 生产构建（full 层；类型检查归 fast 层 check-vue-tsc / check-vue-tsc-tests，这里只跑 vite 构建）
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # web/
cd "$ROOT"
pnpm exec vite build && pnpm exec vite build --config vite.portal.config.ts
