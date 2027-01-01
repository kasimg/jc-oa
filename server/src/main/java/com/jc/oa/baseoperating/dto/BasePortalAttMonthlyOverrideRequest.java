package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * POST /api/base-portal/attendance-monthly/override 单格改判请求（06 号工单）。
 * 仅修改出勤状态与月报核定工时，绝不反写任务工时与产量/绩效。
 */
public record BasePortalAttMonthlyOverrideRequest(
        @NotNull Long baseId,
        @NotBlank String ym,
        @NotNull Long userId,
        @NotBlank String date,
        @NotBlank String attStatus,
        @NotNull BigDecimal approvedHours,
        @NotBlank String overrideReason) {
}
