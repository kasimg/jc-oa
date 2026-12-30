package com.jc.oa.hros.attendance.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.attendance.AttendanceConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/attendance/self/leave-balance 响应壳 (rows = AttendanceLeaveBalancesView,
 * inflight = 刀B B3 审批中在途占用按假种聚合)。身份由会话反查, 只按自己员工 id 过滤
 * (禁前端传他人 id, 结构上不吃 id 参数); 独立读键 attendanceSelfLeaveBalance (照 AttendanceSelfReadResult 手法)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AttendanceConstants.KEY_SELF_LEAVE_BALANCE})
public record AttendanceSelfLeaveBalanceReadResult(Object rows, Object inflight,
        Map<String, List<String>> hiddenColumns) {
}
