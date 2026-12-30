package com.jc.oa.hros.attendance.dto;

/**
 * 挂组回执的「未挂名单」行 (skipBound=true 部门口径专用): 该员工已挂在他组, 本次不动。
 * boundGroupName 组已删折空串。
 */
public record AttendanceMemberSkipView(
        String employeeId,
        String employeeName,
        String boundGroupName) {
}
