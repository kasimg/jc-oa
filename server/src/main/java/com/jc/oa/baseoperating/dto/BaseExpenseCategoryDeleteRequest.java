package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 基地支出分类删除请求（已引用分类在服务端拦截为仅可停用）。
 */
public record BaseExpenseCategoryDeleteRequest(
        @NotNull(message = "请选择要删除的支出分类") Long id) {
}
