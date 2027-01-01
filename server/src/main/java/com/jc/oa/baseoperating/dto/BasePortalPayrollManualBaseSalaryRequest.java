package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 基地门户初期手动填写基本工资请求（07 号工单）。
 */
public record BasePortalPayrollManualBaseSalaryRequest(
        @NotNull Long baseId,
        @NotBlank String ym,
        @NotNull Long userId,
        @NotNull BigDecimal baseSalary,
        String reason) {
}
