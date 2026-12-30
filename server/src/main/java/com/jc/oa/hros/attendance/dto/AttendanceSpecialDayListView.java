package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** 组级特殊日期列表出参 (按组分页不做〔自研定案: 单组日期行演示量级〕)。 */
public record AttendanceSpecialDayListView(
        Long groupId,
        List<AttendanceSpecialDayView> rows) {
}
