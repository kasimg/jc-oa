package com.jc.oa.hros.attendance.dto;

/**
 * 排班行视图 (V148; 排班表/调换班选班共用)。
 */
public record AttendanceScheduleView(
        Long id,
        Long employeeId,
        String employeeName,
        String workDate,
        Long shiftId,
        String shiftName,
        String shiftSpan,
        Long groupId,
        Integer source,
        String sourceText) {
}
