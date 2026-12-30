package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 月度计薪单详情视图 (单人计薪单 + 各项目金额明细, 决策基线4)。
 * totals 三列 (gross/tax/net) 计算前恒 0; columns = item_values 快照逐列展开;
 * attUnconfirmed 同分页口径 (该员工当月考勤月报未确认标注)。
 */
public record PayrollMonthlyDetailView(
        Long id,
        Long employeeId,
        String employeeName,
        Integer statYear,
        Integer statMonth,
        Long groupId,
        String groupName,
        Integer status,
        String statusText,
        BigDecimal grossAmount,
        BigDecimal taxAmount,
        BigDecimal netAmount,
        Boolean attUnconfirmed,
        List<PayrollMonthlyColumnView> columns,
        String createdAt) {
}
