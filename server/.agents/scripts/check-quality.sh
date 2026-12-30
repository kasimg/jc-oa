#!/usr/bin/env bash
# check-quality.sh — 后端 PMD/CPD 前移闸（fast 规则 server.fast.pmd-cpd 的执行体）
# 2026-12-21 质量前移: pmd:check / cpd:check 已从 mvn verify 拆出（pom 只留配置与阈值单源），
# 由 harness/checks/server-quality.mjs 按改动范围决定跑不跑，基线卫生也在那里先行；本脚本只管执行。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # server/

# JDK21 定位单源 (PATH java 与 mvn 实际 JDK 可能不同版本): 见 jdk21-env.sh 头注
. "$(dirname "${BASH_SOURCE[0]}")/jdk21-env.sh"

cd "$ROOT"
exec mvn -q pmd:check pmd:cpd-check -DskipTests
