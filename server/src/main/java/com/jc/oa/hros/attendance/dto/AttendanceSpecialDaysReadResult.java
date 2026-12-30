package com.jc.oa.hros.attendance.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.attendance.AttendanceConstants;
import java.util.List;
import java.util.Map;

/** GET /api/attendance/group/special-days 响应壳 (端点壳约定 {rows, hiddenColumns}; rows = 特殊日期行列表)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AttendanceConstants.KEY_SPECIAL_DAYS})
public record AttendanceSpecialDaysReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
