package com.jc.oa.hros.attendance.dto;

/**
 * POST /api/attendance/simulate/punch 响应视图 (V218 真打): 落流水 (source=7) + 当日日结重算后
 * 的日结行; 未挂组/休息班/非出勤日日结行为 null (日结引擎留痕跳过同审批回写口径)。
 */
public record AttendanceSimulatePunchResultView(AttendancePunchView punch, AttendanceDailyView daily) {
}
