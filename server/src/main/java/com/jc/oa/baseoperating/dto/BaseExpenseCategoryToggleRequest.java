package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 基地支出分类启停请求。
 */
public record BaseExpenseCategoryToggleRequest(
        @NotNull(message = "请选择支出分类") Long id,
        @NotNull(message = "请指定启停状态") Boolean enabled) {
}
