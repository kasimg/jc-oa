package com.jc.oa.baseoperating.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;

/**
 * 基地门户绩效规则批量维护请求（07 号工单）。
 */
public record BasePortalPerfRuleBatchRequest(
        @NotNull Long baseId,
        String ym,
        @NotEmpty @Valid List<RuleDraft> items) {

    public record RuleDraft(
            @NotNull Long pricingDetailId,
            @NotNull String cycleType,
            @NotNull BigDecimal floorQty,
            @NotNull BigDecimal basePerf,
            @NotNull BigDecimal overUnitPrice,
            String reason) {
    }
}
