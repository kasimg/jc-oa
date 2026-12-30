package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** GET /api/attendance/schedule-leaves 数据体 (V149; 分页不做, 区间重叠行全量)。 */
public record AttendanceScheduleLeavesView(List<AttendanceScheduleLeaveView> rows) {
}
