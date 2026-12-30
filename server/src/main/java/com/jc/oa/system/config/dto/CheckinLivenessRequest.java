package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 打卡需活体开关保存入参 (系统配置页「打卡参数」卡, 2026-11-26 活体配置化刀):
 * 关 = 跳过活体段 (恒空结论); 活体仍依赖人脸通道 (mock 恒过 / tencent 不提供 / baidu 真静态活体)。
 */
public record CheckinLivenessRequest(
        @NotNull(message = "开关值不能为空") Boolean required) {
}