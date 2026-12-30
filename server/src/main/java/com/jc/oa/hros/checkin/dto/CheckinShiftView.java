package com.jc.oa.hros.checkin.dto;

import java.util.List;

/**
 * 今日班次锚视图 (GET /api/checkin/self 的 shift 段; 锚单源 = AttendanceCalendarService.shiftFor,
 * 与日结判定同源)。null = 本人未挂考勤组 (App 折「自由打卡」形态);
 * restDay=true = 今日休 (排班制无排班行 / 固定制非工作日 / 休息班), 灰条照打不拦 (企微口径)。
 */
public record CheckinShiftView(
        String shiftName,
        Integer shiftType,
        Boolean restDay,
        List<CheckinStageView> stages,
        Integer graceMinutes,
        String cardStart,
        String cardEnd) {
}
