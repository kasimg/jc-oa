#!/usr/bin/env bash
# check-vitest.sh — Vitest 全量单测
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # web/
cd "$ROOT"
exec pnpm exec vitest run
