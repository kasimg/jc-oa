package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 基地门户月度计薪封账请求（07 号工单）。
 */
public record BasePortalPayrollSealRequest(
        @NotNull Long baseId,
        @NotBlank String ym) {
}
