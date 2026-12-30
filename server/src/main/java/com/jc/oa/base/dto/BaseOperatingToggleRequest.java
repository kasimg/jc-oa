package com.jc.oa.base.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 基地经营核算开关切换请求 (POST /api/base/operating/toggle)。
 */
public record BaseOperatingToggleRequest(@NotNull Long id, @NotNull Boolean operatingEnabled) {
}
