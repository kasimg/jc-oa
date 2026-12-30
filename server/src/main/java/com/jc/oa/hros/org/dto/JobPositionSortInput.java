package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** set-sort 明细行: 职务 id + 新排序值 (沙箱裁量形状, 原站载荷未观测)。 */
public record JobPositionSortInput(
        @NotBlank(message = "id 为必填") String id,
        @NotNull(message = "排序值为必填") Integer sort) {
}
