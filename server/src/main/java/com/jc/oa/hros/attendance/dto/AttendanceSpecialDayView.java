package com.jc.oa.hros.attendance.dto;

/**
 * 组级特殊日期行视图 (V144 刀1)。日期出 yyyy-MM-dd, 类型 1无需打卡/2需打卡出码+文案。
 */
public record AttendanceSpecialDayView(
        Long id,
        Long groupId,
        String specialDate,
        Integer dayType,
        String dayTypeText) {
}
