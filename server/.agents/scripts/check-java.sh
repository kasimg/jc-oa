#!/usr/bin/env bash
# check-java.sh — Checkstyle + ArchUnit/纪律单测（单 JVM 快门禁）
# 独立执行体：harness 规则 server.fast.checkstyle-archunit（server/verify.sh 已薄转发编排器，不再直调本脚本）。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # server/

# JDK21 定位单源 (PATH java 与 mvn 实际 JDK 可能不同版本): 见 jdk21-env.sh 头注
. "$(dirname "${BASH_SOURCE[0]}")/jdk21-env.sh"

cd "$ROOT"
# WriteEndpointArchTest (写映射 ⊆ writeAcl 字节码对账) + PermissionPolicyFreshTest (生成器输出逐字节)
# 自审计覆盖刀 (2026-10-31) 进快闸: 写闸对未登记写映射 fail-closed, 漏重跑生成器必须在提交时就红
# ConvergeRulesTest (2026-11-01 写法统一刀) 进快闸: 分页/留痕/下载/测试夹具四族单源钉
# DomainBoundaryTest/DomainFacadeTest (2026-11-06 数据域清欠期②) 进快闸: 跨域数据面/注入面闸 + 清单陈旧即红
# TxnBoundaryTest (2026-11-07 事务边界刀) 进快闸: 写库点必在事务注解之下 + QueryService 类级只读 + 豁免陈旧即红
# EntityBaseTest (2026-11-07 基类实体刀) 进快闸: 实体三值 (BaseEntity/AppendOnlyEntity/欠账登记) + 遮蔽禁令 + 陈旧即红
# OaMetaObjectHandlerTest (2026-11-07 审计填充刀) 进快闸: 更新侧覆盖写纯单测 (不起容器), 改回只填空值即红
# PayrollEngineIsolationTest (2026-11-10 C 刀接线, B 刀产物): engine 包只依赖 SPI 载体/常量/enums/
# support/事实投影行 (B 刀实现对存量误报游离名单外, C 刀兑现注释放行面后进闸)
# (full 退出收工链后, 不进 fast 等于没人跑)
# PMD 基线卫生 (2026-11-08 ub-mode 蒸馏刀并轨, 2026-12-23 并入 server.fast.pmd-cpd):
# 原刀 E (2026-11-07) 的陈旧行检查与只减不增现由 harness/checks/server-quality.mjs 在
# pmd:check/cpd:check 前统一跑 —— 同一张表只有一条通道, 本脚本不再复制。

exec mvn -q checkstyle:check test \
  -DargLine='-Xmx1000m' \
  -Dtest='ArchitectureTest,NamingGateTest,DisciplineRulesTest,ConvergeRulesTest,WriteEndpointArchTest,PermissionPolicyFreshTest,DomainBoundaryTest,DomainFacadeTest,HrosCycleTest,TxnBoundaryTest,EntityBaseTest,OaMetaObjectHandlerTest,PayrollEngineIsolationTest' \
  -DfailIfNoTests=false -Dsurefire.failIfNoSpecifiedTests=false
