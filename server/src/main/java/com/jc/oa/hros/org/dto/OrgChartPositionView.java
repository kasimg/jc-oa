package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 架构图内嵌岗位框 (挂在部门节点 positions 下)。
 * parentId 只在父子岗位同属本部门时给出 (画布按它串联上下级), 跨部门汇报关系不画线;
 * 多父岗位取 id 最小的同部门父岗。根岗位 parentId 为 null, 序列化层省略。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrgChartPositionView(Long id, String name, Long parentId) {
}
