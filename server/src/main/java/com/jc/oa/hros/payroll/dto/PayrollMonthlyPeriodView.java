package com.jc.oa.hros.payroll.dto;

/**
 * 月度计薪单有单期间行 (筛选联动刀): 全站月度计薪单期间筛选候选唯一数据源
 * GET /api/payroll/monthlies/periods 的窄投影 —— 只含 组/年/月,
 * 同组同年月多张单 (多人) 去重为一行, 不拼组名与人数 (候选不要重查询)。
 */
public record PayrollMonthlyPeriodView(
        Long groupId,
        Integer year,
        Integer month) {
}