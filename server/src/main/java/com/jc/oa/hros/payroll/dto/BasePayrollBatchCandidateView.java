package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;

/**
 * 基地电子工资条批与工资发放批建批候选人视图 (V467 ticket 09):
 * 跨考勤组列出基地当月所有已封账 (status=3) 员工，带考勤组归属与分列防重资格状态。
 */
public record BasePayrollBatchCandidateView(
        Long monthlyId,
        Long employeeId,
        String empNo,
        String employeeName,
        Long groupId,
        String groupName,
        Integer sealVersion,
        BigDecimal grossAmount,
        BigDecimal taxAmount,
        BigDecimal netAmount,
        boolean eligible,
        String ineligibleReason,
        Long existingBatchId,
        String existingBatchName) {
}
