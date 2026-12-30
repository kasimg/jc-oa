package com.jc.oa.hros.attendance.dto;

import java.util.List;

/**
 * 自助月打卡日历 = 月汇总行 (与 /api/attendance/self/monthly 同源同值) + 当月逐日格
 * (日期升序, 自然月 ≤31 格)。月行与日结行复用 AttendanceMonthlyQueryService.monthlyDetail,
 * 不另写汇总逻辑〔任务计划定案〕。
 */
public record AttendanceSelfCalendarView(
        AttendanceMonthlyView monthly,
        List<AttendanceSelfCalendarDayView> days) {
}
