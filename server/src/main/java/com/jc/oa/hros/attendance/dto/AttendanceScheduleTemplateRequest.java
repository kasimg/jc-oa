package com.jc.oa.hros.attendance.dto;

/**
 * POST /api/attendance/schedule/import-template 请求体: 排班制组 + 当前显示周期月标签
 * (YYYY-MM 结束月口径, 模板带出该组在册员工姓名/账号 + 上月 21 ~ 本月 20 日期列)。
 */
public record AttendanceScheduleTemplateRequest(
        String groupId,
        String month) {
}