package com.jc.oa.hros.org.dto;

import java.util.List;

/**
 * 部门树节点视图 (GET /api/org/departments 行形态)。
 * childCount = 直属未删子部门数 (前端「删除预校验」提示用); children = 递归子集。
 * code 为迁移期兼容镜像列 (= serialNo, 前端升级刀后摘除); status 为部门反向编号 (2 启用)。
 */
public record DepartmentNodeView(
        Long id,
        Long parentId,
        String name,
        String serialNo,
        String code,
        Integer category,
        String categoryName,
        Integer status,
        String statusText,
        Integer sort,
        int childCount,
        List<DepartmentNodeView> children) {
}
