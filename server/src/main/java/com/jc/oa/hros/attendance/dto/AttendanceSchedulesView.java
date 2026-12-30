package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** 排班表出参 (V148; 按日期区间×组/人过滤, 分页不做〔自研定案: 区间×人数演示量级〕)。 */
public record AttendanceSchedulesView(List<AttendanceScheduleView> rows) {
}
