package com.jc.oa.hros.attendance.dto;

/** 排班导入行/格级错误 (row 为 Excel 行号, 1 起; 表头错误 row=0) */
public record AttendanceScheduleImportErrorView(
        int row,
        String employeeName,
        String workDate,
        String message) {
}
