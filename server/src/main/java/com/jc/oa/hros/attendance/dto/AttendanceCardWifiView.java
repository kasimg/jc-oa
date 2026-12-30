package com.jc.oa.hros.attendance.dto;

/**
 * 打卡 WiFi 行视图 (台账列表/门户打卡选择共用, V144 刀1)。
 */
public record AttendanceCardWifiView(
        Long id,
        String ssid,
        String mac,
        Long cardPointId,
        String createdAt) {
}
