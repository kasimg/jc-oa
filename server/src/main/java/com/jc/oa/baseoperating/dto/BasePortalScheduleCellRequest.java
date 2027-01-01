package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/base-portal/schedules/cell 单日调班请求（06 号工单）。
 */
public record BasePortalScheduleCellRequest(
        @NotNull Long baseId,
        @NotBlank String ym,
        @NotNull Long userId,
        @NotBlank String date,
        @NotBlank String shiftCode) {
}
