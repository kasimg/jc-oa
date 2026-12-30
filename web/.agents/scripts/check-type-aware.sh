#!/usr/bin/env bash
# check-type-aware.sh — type-aware ESLint 高档（2026-12-21 起前移为 fast 规则 web.fast.type-aware）
# 无参: 全量 lint:ta（eslint.typeaware.js 只管两条规则, 见其头注）
# 有参: 只查传入文件（web/ 相对路径, 由 harness/checks/web-type-aware.mjs 按改动范围传入）
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # web/
cd "$ROOT"
if [ "$#" -gt 0 ]; then
  exec pnpm exec eslint --config eslint.typeaware.js "$@" --max-warnings 0
fi
exec pnpm run lint:ta
