package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 仅备案直录软作废请求（原因必填；需付款单拒绝由此作废）。
 */
public record BaseExpenseFilingVoidRequest(
        @NotNull(message = "请选择支出记录") Long id,
        @Size(max = 255, message = "作废原因至多 255 字")
        String reason) {
}
