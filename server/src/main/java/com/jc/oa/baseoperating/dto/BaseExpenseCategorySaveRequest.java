package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 基地支出分类新增或修改名称/排序请求。
 */
public record BaseExpenseCategorySaveRequest(
        Long id,
        @NotBlank(message = "分类名称不能为空")
        @Size(max = 60, message = "分类名称至多 60 字")
        String name,
        Integer sortNum) {
}
