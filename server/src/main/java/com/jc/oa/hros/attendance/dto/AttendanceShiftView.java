package com.jc.oa.hros.attendance.dto;

import java.math.BigDecimal;

/**
 * 班次行视图 (列表/写端点回显共用; V220 企微式「上班区间+午休」模型)。时刻出 HH:mm 字符串
 * (ISO 词面, 空出空串); workHours 服务端折算值 (小时一位小数); span 连写词面由
 * AttendanceStageUtils.spanText 带出; 上下午时长前端按区间+午休自派生 (编辑页实时预览)。
 */
public record AttendanceShiftView(
        Long id,
        String name,
        Integer shiftType,
        String shiftTypeText,
        String workStart,
        String workEnd,
        String restStart,
        String restEnd,
        String cardStart,
        String cardEnd,
        Integer graceMinutes,
        BigDecimal workHours,
        String span,
        String color,
        Boolean isDefault,
        String createdAt) {
}
