package com.jc.oa.hros.attendance.dto;

/**
 * 节假日行视图 (按年列表, V144 刀1)。日期出 yyyy-MM-dd, 类型 1休/2班出码+文案。
 */
public record AttendanceHolidayView(
        Long id,
        String holidayDate,
        Integer dayType,
        String dayTypeText,
        String name,
        String createdAt) {
}
