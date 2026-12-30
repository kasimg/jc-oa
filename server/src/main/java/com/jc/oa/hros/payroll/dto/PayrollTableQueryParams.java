package com.jc.oa.hros.payroll.dto;

/**
 * 薪酬读端点表头筛选、排序与兼容旧筛选参数的统一查询绑定对象。
 */
public record PayrollTableQueryParams(
        String keyword,
        String groupId,
        String year,
        String month,
        String status,
        String module,
        String departmentId,
        String colFilters,
        String sortKey,
        String sortDir) {
}
