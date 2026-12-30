package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 打卡需拍照开关保存入参 (系统配置页「打卡参数」卡, 2026-11-25 拍照配置化刀):
 * 关 = 范围内打卡免拍照; 外勤打卡必拍不受开关影响 (服务端 FIELD_PHOTO_REQUIRED 兜底)。
 */
public record CheckinPhotoRequest(
        @NotNull(message = "开关值不能为空") Boolean required) {
}