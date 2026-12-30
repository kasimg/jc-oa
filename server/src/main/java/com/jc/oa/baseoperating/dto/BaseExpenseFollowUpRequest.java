package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 基地支出付款跟进切换请求（停止跟进 / 恢复跟进）。
 */
public record BaseExpenseFollowUpRequest(
        @NotNull(message = "请指定基地支出单") Long expenseId,
        @NotNull(message = "请指定跟进状态") Boolean stopped,
        String note) {
}
