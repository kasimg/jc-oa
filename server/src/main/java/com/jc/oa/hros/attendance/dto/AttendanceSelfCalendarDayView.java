package com.jc.oa.hros.attendance.dto;

import java.util.List;

/**
 * 自助月打卡日历日格 (GET /api/attendance/self/calendar 行形)。
 * workDate 出 yyyy-MM-dd; 应上班次锚与日结引擎同构 —— 休日/未挂组/休息班班次词面出空串;
 * 日状态取自当月日结行 (未重算日无日结行: status 出 null / statusText 出空串, 卡流水仍现);
 * punches = 当日实打卡 (时刻升序, 含班段/类型/来源词面, 复用 AttendancePunchView)。
 */
public record AttendanceSelfCalendarDayView(
        String workDate,
        boolean workday,
        String shiftName,
        String shiftSpan,
        Integer status,
        String statusText,
        List<AttendancePunchView> punches) {
}
