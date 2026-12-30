package com.jc.oa.hros.attendance.dto;

/**
 * 排班网格请假覆盖行 (V149): 与区间重叠的已批假单按员工投影。
 * leaveTypeText 表字典优先枚举兜底; 半天档不投影 (展示只到「哪天请的什么假」粒度)。
 */
public record AttendanceScheduleLeaveView(
        Long employeeId,
        Integer leaveType,
        String leaveTypeText,
        String startDate,
        String endDate) {
}
