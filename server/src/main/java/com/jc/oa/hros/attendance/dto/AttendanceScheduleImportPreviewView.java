package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** 排班导入预检结果 (零写入): ready=校验全部通过; filled/cleared 为将填充/清空排班格数; errors 为逐行错误 */
public record AttendanceScheduleImportPreviewView(
        boolean ready,
        int total,
        int filled,
        int cleared,
        List<AttendanceScheduleImportErrorView> errors) {
}