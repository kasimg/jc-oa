package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 基地内部结算明细行软删除请求（保留月单与全部历史留痕，reason 必填由校验器归口抛 BASEOP-1058）。
 */
public record BaseInternalSettleDeleteLineRequest(
        @NotNull Long lineId,
        String reason) {
}
