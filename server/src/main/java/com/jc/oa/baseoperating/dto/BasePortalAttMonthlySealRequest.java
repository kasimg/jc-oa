package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/base-portal/attendance-monthly/seal 月度封账请求（06 号工单）。
 */
public record BasePortalAttMonthlySealRequest(
        @NotNull Long baseId,
        @NotBlank String ym) {
}
