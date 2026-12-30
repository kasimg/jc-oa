package com.jc.oa.base.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 基地启停请求 (POST /api/base/status)。
 */
public record BaseStatusRequest(@NotNull Long id, @NotNull Integer status) {
}
