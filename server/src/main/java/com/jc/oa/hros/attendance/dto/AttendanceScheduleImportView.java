package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** 排班 Excel 导入结果 (imported=false 时 errors 非空且未写任何排班: 整批校验不通过不落库) */
public record AttendanceScheduleImportView(
        boolean imported,
        int total,
        int filled,
        int cleared,
        List<AttendanceScheduleImportErrorView> errors) {
}
