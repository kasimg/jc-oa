package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 基地内部结算明细行保存请求（lineId 为空 = 新增并按需自动建月单；非空 = 更正原行，reason 必填）。
 */
public record BaseInternalSettleSaveLineRequest(
        Long lineId,
        @NotBlank String projectCode,
        @NotNull Long baseId,
        @NotBlank String attributionMonth,
        @NotNull Long pricingDetailId,
        @NotNull BigDecimal approvedQty,
        @NotNull BigDecimal unitPrice,
        Integer coef,
        BigDecimal bonus,
        String remark,
        String reason) {
}
