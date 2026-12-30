package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 财务软作废需付款基地支出请求（仅尚无任何收付流水时允许，权限点 baseoperating.payment）。
 */
public record BaseExpensePayableVoidRequest(
        @NotNull(message = "请指定基地支出单") Long id,
        @NotBlank(message = "请填写作废原因") String reason) {
}
