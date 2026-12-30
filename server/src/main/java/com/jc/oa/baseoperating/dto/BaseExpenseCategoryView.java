package com.jc.oa.baseoperating.dto;

/**
 * 基地支出分类字典视图行。
 */
public record BaseExpenseCategoryView(
        Long id,
        String name,
        Integer sortNum,
        Boolean enabled,
        Boolean preset,
        Boolean referenced) {
}
