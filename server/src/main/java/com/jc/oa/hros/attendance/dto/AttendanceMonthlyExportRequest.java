package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/monthly/export 请求体 (月报导出, V149)。
 * 筛选复用月报表读口语义 (employeeId/departmentId 非法同未筛选; hasException 只看异常行)。
 */
public record AttendanceMonthlyExportRequest(
        @NotBlank(message = "年份为必填") @Size(max = 4, message = "年份过长") String year,
        @NotBlank(message = "月份为必填") @Size(max = 2, message = "月份过长") String month,
        @Size(max = 20, message = "员工 id 过长") String employeeId,
        @Size(max = 20, message = "部门 id 过长") String departmentId,
        Boolean hasException,
        @Size(max = 20, message = "考勤组 id 过长") String groupId,
        String colFilters,
        String sortKey,
        String sortDir) {

    public AttendanceMonthlyExportRequest(String year, String month, String employeeId,
            String departmentId, Boolean hasException) {
        this(year, month, employeeId, departmentId, hasException, null, null, null, null);
    }
}
