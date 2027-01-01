package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 基地门户 Web 端上班/下班打卡请求（V491 覆盖 V263 限制）。
 */
public record BasePortalClockInRequest(
        @NotNull Long baseId,
        @NotBlank String action,
        @NotBlank String entryDate) {
}
