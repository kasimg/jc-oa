package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 新增基地经营微调请求（POST /api/base-operating/adjustment/create）。
 */
public record BaseOperatingAdjustmentCreateRequest(
        @NotNull Long baseId,
        String attributionMonth,
        @NotNull Long categoryId,
        @NotNull BigDecimal amount,
        String reason) {
}
