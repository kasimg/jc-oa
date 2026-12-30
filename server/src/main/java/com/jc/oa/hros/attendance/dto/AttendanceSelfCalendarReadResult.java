package com.jc.oa.hros.attendance.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.attendance.AttendanceConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/attendance/self/calendar 响应壳 (rows = AttendanceSelfCalendarView)。
 * 身份由会话反查, 行恒「自己」(照 AttendanceSelfMonthlyReadResult 手法, 独立读键
 * attendanceSelfCalendar; 月汇总/日结行与 self/monthly 同源复用 monthlyDetail)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AttendanceConstants.KEY_SELF_CALENDAR})
public record AttendanceSelfCalendarReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
