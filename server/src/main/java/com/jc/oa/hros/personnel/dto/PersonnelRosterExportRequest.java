package com.jc.oa.hros.personnel.dto;

/**
 * POST /api/personnel/employee/roster/export 请求体 (可选, 全部参数兼容查询串与 JSON 体)。
 */
public record PersonnelRosterExportRequest(
        Integer type,
        String keyword,
        String departmentId,
        String positionId,
        String workType,
        String workStatus,
        String sex,
        String education,
        String jobLevelId,
        String hireDateFrom,
        String hireDateTo,
        String contractFrom,
        String contractTo,
        String colFilters,
        String sortKey,
        String sortDir) {
}
