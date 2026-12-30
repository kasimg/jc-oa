package com.jc.oa.hros.org.dto;

/**
 * 岗位候选行 (2026-11-07 数据源单源刀): 全站岗位下拉唯一数据源
 * GET /api/org/positions/options 的窄投影 —— 只含 id/名称/编号/部门/状态,
 * 含停用行 (存量引用回显与合并目标都要能选到, 前端按场景标记/过滤)。
 */
public record OrgPositionOptionView(
        Long id,
        String name,
        String jobTitleNumber,
        Long departmentId,
        Integer status) {
}
