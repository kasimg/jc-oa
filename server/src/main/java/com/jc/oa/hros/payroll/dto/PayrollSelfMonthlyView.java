package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 门户自助月度工资条行 (GET /api/payroll/self/monthly; 只出「已确认锁定」单,
 * 列表携带逐列快照省详情一口)。行刻意不回显 employeeId —— 自助面身份恒为会话本人,
 * 回显 id 只会营造「可以吃别人 id」的错觉 (self 口结构上不吃员工 id, 照 AttendanceSelfController 口径)。
 */
public record PayrollSelfMonthlyView(
        Long id,
        Integer statYear,
        Integer statMonth,
        BigDecimal grossAmount,
        BigDecimal taxAmount,
        BigDecimal netAmount,
        List<PayrollSelfMonthlyColumnView> columns) {
}
