package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/base-portal/attendance-monthly/unseal 月度反封账请求（06 号工单）。
 */
public record BasePortalAttMonthlyUnsealRequest(
        @NotNull Long baseId,
        @NotBlank String ym,
        @NotBlank String reason) {
}
