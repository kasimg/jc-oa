package com.jc.oa.hros.attendance.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.attendance.AttendanceConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/attendance/self/monthly 响应壳 (rows = AttendanceMonthlyDetailView, 复用管理面单人月明细视图)。
 * 身份由会话反查, 行恒「自己」(照 AttendanceSelfReadResult 手法, 独立读键 attendanceSelfMonthly)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AttendanceConstants.KEY_SELF_MONTHLY})
public record AttendanceSelfMonthlyReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
