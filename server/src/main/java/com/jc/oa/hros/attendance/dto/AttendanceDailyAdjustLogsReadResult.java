package com.jc.oa.hros.attendance.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.attendance.AttendanceAdjustConstants;
import java.util.List;
import java.util.Map;

/** GET /api/attendance/daily-adjust/logs 响应壳 (刀 E ▲留痕浮层数据源)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AttendanceAdjustConstants.KEY_DAILY_ADJUST_LOGS})
public record AttendanceDailyAdjustLogsReadResult(Object rows,
        Map<String, List<String>> hiddenColumns) {
}
