package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;

/**
 * 三合一统一录入弹窗批量保存请求。
 */
public record BasePortalDailyEntryBatchSaveRequest(
        @NotNull Long baseId,
        @NotBlank String entryDate,
        String source,
        @NotNull List<EntryLine> lines) {

    public record EntryLine(
            @NotNull Long taskId,
            @NotNull BigDecimal hours,
            BigDecimal yieldQty) {
    }
}
