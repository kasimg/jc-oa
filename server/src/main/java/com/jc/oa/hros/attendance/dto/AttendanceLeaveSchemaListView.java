package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** 假期方案列表出参 (V146; 分页不做)。 */
public record AttendanceLeaveSchemaListView(List<AttendanceLeaveSchemaView> rows) {
}
