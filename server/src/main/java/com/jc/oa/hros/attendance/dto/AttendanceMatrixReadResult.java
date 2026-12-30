package com.jc.oa.hros.attendance.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.attendance.AttendanceAdjustConstants;
import java.util.List;
import java.util.Map;

/** GET /api/attendance/matrix 响应壳 (刀 E; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AttendanceAdjustConstants.KEY_MATRIX})
public record AttendanceMatrixReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
