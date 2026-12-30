package com.jc.oa.hros.org.dto;

/**
 * 部门平铺搜索行视图 (GET /api/org/department/select-search)。
 * 照 §7.1 list/select_search 实测: 平铺全树 + fullName 斜杠全路径; level 为根起算层级 (根=1)。
 */
public record DepartmentSelectRowView(
        Long id,
        Long parentId,
        String name,
        String fullName,
        Integer level,
        Integer status,
        String statusText,
        Integer category,
        String categoryName,
        String serialNo) {
}
