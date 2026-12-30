package com.jc.oa.hros.attendance.dto;

/**
 * GET /api/attendance/self 门户自助总览行 (身份 + 班次基准 + 今日首末卡)。
 * 口径:
 * ① employeeId/employeeName = 会话 sys_user_id → hros_employee.sys_user_id 桥接列反查 (禁前端传,
 *    反查不到 ATT-1040); employeeId 回显仅供前端把「我的日汇总」筛选指回自己;
 * ② 未挂考勤组: groupId/groupName/上下班时刻出 null/空串、workdayToday 恒 false (打卡仍允许,
 *    日结无基准口径照管理面 EMPLOYEE_NO_GROUP);
 * ③ onPunchAt/offPunchAt = 今日最早上班卡 / 最晚下班卡 (流水按时刻升序取首末), 未打为空串。
 */
public record AttendanceSelfView(
        Long employeeId,
        String employeeName,
        Long groupId,
        String groupName,
        String workStartTime,
        String workEndTime,
        boolean workdayToday,
        String workDate,
        String onPunchAt,
        String offPunchAt) {
}
