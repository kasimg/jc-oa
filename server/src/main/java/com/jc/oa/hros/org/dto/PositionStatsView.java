package com.jc.oa.hros.org.dto;

import java.util.List;

/**
 * 岗位列表统计列 (GET /api/org/positions 每行附带的原站统计列 + 维名)。
 * 语义口径见 OrgPositionEmpStatEnum / OrgPositionQueryService 注释。
 */
public record PositionStatsView(
        int currentEmpCount,
        int fullEmpCount,
        int onleaveEmpCount,
        int departingEmpCount,
        int intentEmpCount,
        int subEmpCount,
        List<Long> depSet,
        String departmentName,
        String jobTitleGroupFullname) {
}
