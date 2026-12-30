package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** 节假日按年列表出参 (分页不做〔自研定案: 年 ≤ 366 行演示量级〕)。 */
public record AttendanceHolidayListView(
        int year,
        List<AttendanceHolidayView> rows) {
}
