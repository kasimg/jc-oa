package com.jc.oa.hros.attendance.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.attendance.AttendanceConstants;
import java.util.List;
import java.util.Map;

/** GET /api/attendance/groups/options 响应壳 (数据源单源刀读键; rows = List<AttendanceGroupOptionView>)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AttendanceConstants.KEY_GROUP_OPTIONS})
public record AttendanceGroupOptionsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
