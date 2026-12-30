package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 架构图节点视图 (原站 org_chart/detail, §7.10 载荷全集 + 沙箱岗位内嵌)。
 * 同一记录承载三类节点: 根 (type=1) / 部门 (type=2) / 管理机构 (type=4);
 * 无意义的字段置 null 并在序列化层省略 (NON_NULL), 避免根节点带出空壳字段。
 * positions 仅部门节点填 (启用岗位, 建档顺序升序); 其余节点为 null 被省略。
 * id 用字符串承载: 根固定 "0", 部门/机构为库内 bigint 的十进制形态 (与全局 Long→String 口径一致)。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrgChartNodeView(
        String id,
        String name,
        Integer type,
        String supDepartmentId,
        Long leaderId,
        String leaderName,
        String leaderJobTitle,
        Integer count,
        Integer fullCount,
        Boolean isInUserManagement,
        Boolean showOrganization,
        List<OrgChartNodeView> list,
        List<Object> deputy,
        List<OrgChartPositionView> positions) {
}
