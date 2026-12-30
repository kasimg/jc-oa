package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 打卡定位方式保存入参 (考勤设置「打卡方式」签打卡参数卡, 2026-12-24 定位方式切换刀):
 * amap = 高德定位 (GCJ02) / system = 手机系统定位 (WGS84); 服务端二次校验值域。
 */
public record CheckinLocationProviderRequest(
        @NotBlank(message = "定位方式不能为空") String provider) {
}