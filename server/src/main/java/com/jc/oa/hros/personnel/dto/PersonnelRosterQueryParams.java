package com.jc.oa.hros.personnel.dto;

/**
 * 花名册与交叉分面读端点共享查询参数绑定对象 (兼容旧查询参数 + 新增 colFilters/sortKey/sortDir)。
 */
public record PersonnelRosterQueryParams(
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
