package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/payroll/monthly/revert-value 请求体 (覆盖贴片恢复, C-2 贴片刀)。
 * 撤引擎列覆盖贴片回原计算值 (定案 14 可恢复); 无贴片拒 SAL-1121, 锁定拒 SAL-1043 既有。
 */
public record PayrollMonthlyRevertRequest(
        @NotBlank(message = "计薪单 id 为必填") @Size(max = 20, message = "计薪单 id 过长") String monthlyId,
        @NotBlank(message = "工资项目 id 为必填") @Size(max = 20, message = "工资项目 id 过长") String itemId) {
}
