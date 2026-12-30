package com.jc.oa.hros.attendance.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.attendance.AttendanceConstants;
import java.util.List;
import java.util.Map;

/** GET /api/attendance/monthly/confirms 响应壳 (rows = AttendanceMonthlyConfirmsView)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AttendanceConstants.KEY_MONTHLY_CONFIRMS})
public record AttendanceMonthlyConfirmsReadResult(Object rows,
        Map<String, List<String>> hiddenColumns) {
}
