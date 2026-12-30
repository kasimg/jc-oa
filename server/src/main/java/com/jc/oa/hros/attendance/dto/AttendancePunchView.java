package com.jc.oa.hros.attendance.dto;

/**
 * 打卡流水行视图 (V144 扩列: 班段 stageNo 1~3 + 来源 source 1~4 及文案;
 * 时刻出 yyyy-MM-dd HH:mm:ss, 日期/空值出空串口径同 ApprovalMapping)。
 */
public record AttendancePunchView(
        Long id,
        Long employeeId,
        String employeeName,
        String workDate,
        Integer punchType,
        String punchTypeText,
        Integer stageNo,
        Integer source,
        String sourceText,
        String punchedAt) {
}
