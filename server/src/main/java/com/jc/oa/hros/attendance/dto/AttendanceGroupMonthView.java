package com.jc.oa.hros.attendance.dto;

/**
 * 考勤组×月封账回显 (V292 整组封账/解封共用): groupId/year/month 定位 + 当前 sealed 与封账时刻。
 * 解封回显 sealed=false, sealedAt 空串 (sealed_at 列保留上次封账时刻供审计, 不回显)。
 */
public record AttendanceGroupMonthView(
        Long groupId,
        Integer statYear,
        Integer statMonth,
        boolean sealed,
        String sealedAt,
        Long baseId) {
}