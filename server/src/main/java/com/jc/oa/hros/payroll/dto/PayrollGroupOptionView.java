package com.jc.oa.hros.payroll.dto;

/**
 * 薪资配置候选行 (2026-11-07 数据源单源刀; V291 合组刀语义): 全站薪资配置下拉唯一数据源
 * GET /api/payroll/groups/options 的窄投影 —— id = 配置行 id, name = 绑定考勤组名,
 * enabled = 考勤组启用位; 不拼模板名与成员数 (候选不要重查询)。
 */
public record PayrollGroupOptionView(
        Long id,
        String name,
        Boolean enabled) {
}
