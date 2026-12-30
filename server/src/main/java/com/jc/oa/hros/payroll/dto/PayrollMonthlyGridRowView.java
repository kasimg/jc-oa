package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 月度计薪单整表网格行 (C-2 贴片刀; 定案 13 行 = 组内员工, 列 = 模板全部薪资项目动态列)。
 * employeeName 由调用方维表带入; columns = 列值快照 (含贴片位 overridden/origAmount,
 * 网格贴片格徽标与悬停原值消费)。
 */
public record PayrollMonthlyGridRowView(
        Long id,
        Long employeeId,
        String employeeName,
        Integer status,
        String statusText,
        BigDecimal grossAmount,
        BigDecimal taxAmount,
        BigDecimal netAmount,
        List<PayrollMonthlyColumnView> columns) {
}
