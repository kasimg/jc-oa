package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 补卡时限天数保存入参 (考勤设置「打卡方式」签打卡参数卡, 2026-12-15 补卡时限刀):
 * 全局默认值, 考勤组级 patch_card_days 优先; 0 = 仅当天; ≥0 服务端二次校验。
 */
public record PatchCardDaysRequest(
        @NotNull(message = "天数不能为空") Integer days) {
}