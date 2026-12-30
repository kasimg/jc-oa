package com.jc.oa.hros.attendance.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.attendance.AttendanceConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/attendance/self/leave-estimate 响应壳 (rows = AttendanceLeaveEstimateView)。
 * 身份由会话反查 (禁前端传他人 id, 结构上不吃 id 参数);
 * 独立读键 attendanceSelfLeaveEstimate (照 AttendanceSelfLeaveBalanceReadResult 手法)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AttendanceConstants.KEY_SELF_LEAVE_ESTIMATE})
public record AttendanceSelfLeaveEstimateReadResult(Object rows,
        Map<String, List<String>> hiddenColumns) {
}
