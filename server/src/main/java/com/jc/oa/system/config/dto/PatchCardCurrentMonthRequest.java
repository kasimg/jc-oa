package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 补卡仅限当月开关保存入参 (考勤设置「打卡方式」签打卡参数卡, 2026-12-15 补卡时限刀):
 * 开 = 补卡日期须与今天同自然月 (APR-1151), 关 = 不拦跨月 (天数窗口/月限照旧)。
 */
public record PatchCardCurrentMonthRequest(
        @NotNull(message = "开关值不能为空") Boolean required) {
}