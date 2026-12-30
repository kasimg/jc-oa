package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/card-wifi/save 请求体 (新增/编辑打卡 WiFi, V144 刀1)。
 * 必填链照企微 card_wifi 取证: ssid/mac; ssid+mac 未删行内唯一 (ATT-1055)。
 */
public record AttendanceCardWifiSaveRequest(
        String id,
        @NotBlank(message = "WiFi 名称为必填") @Size(max = 64, message = "WiFi 名称过长")
        String ssid,
        @NotBlank(message = "MAC 地址为必填") @Size(max = 32, message = "MAC 地址过长")
        String mac,
        Long cardPointId) {
}
