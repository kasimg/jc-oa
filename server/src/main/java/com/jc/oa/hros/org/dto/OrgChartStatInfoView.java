package com.jc.oa.hros.org.dto;

/**
 * 架构图统计卡 (GET /api/org/chart/stat-info, 原站 organization/stat_info)。
 * deptCount 口径见 OrgChartQueryService: 含公司根节点 (原站「2 部门时 = 3」, §7.10);
 * deptLevel = 部门最大层级 (公司根不占层, 空树 0)。
 */
public record OrgChartStatInfoView(int count, int deptCount, int deptLevel) {
}
