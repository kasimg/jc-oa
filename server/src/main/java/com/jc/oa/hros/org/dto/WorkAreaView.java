package com.jc.oa.hros.org.dto;

/** 工作区域行视图 (写端点回显; 树读口用 WorkAreaNodeView)。 */
public record WorkAreaView(
        Long id,
        String name,
        Long parentId,
        Integer level,
        Integer sort) {
}
