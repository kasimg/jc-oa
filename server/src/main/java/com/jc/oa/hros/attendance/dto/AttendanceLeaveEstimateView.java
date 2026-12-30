package com.jc.oa.hros.attendance.dto;

import java.math.BigDecimal;

/**
 * 请假时长试算视图 (刀B B4, GET /api/attendance/self/leave-estimate): hours 一位小数 /
 * days 整天 1 半天档 0.5 / minutes 实际段分钟 (调休余额比较用) / naturalDays 自然日跨度 /
 * restDays 非出勤日数 (前端小字「含休息日 N 天，已排除」) / hasGroup 已挂考勤组 (未挂组全零)。
 * 与发起预检同一精算口 (考勤日历逐出勤日 × 当日班次)。
 */
public record AttendanceLeaveEstimateView(
        BigDecimal hours,
        BigDecimal days,
        Integer minutes,
        Integer naturalDays,
        Integer restDays,
        Boolean hasGroup) {
}
