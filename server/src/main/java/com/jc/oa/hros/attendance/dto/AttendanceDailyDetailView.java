package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** 单人单日明细 = 日汇总行 + 当日打卡流水 (流水按时刻升序)。 */
public record AttendanceDailyDetailView(
        AttendanceDailyView daily,
        List<AttendancePunchView> punches) {
}
