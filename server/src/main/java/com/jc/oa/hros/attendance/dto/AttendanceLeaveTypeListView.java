package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** 假种字典列表出参 (V146; 分页不做, 14 行演示量级)。 */
public record AttendanceLeaveTypeListView(List<AttendanceLeaveTypeView> rows) {
}
