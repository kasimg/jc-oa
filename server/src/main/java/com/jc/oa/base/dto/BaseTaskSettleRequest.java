package com.jc.oa.base.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 月度结算请求 (POST /api/base/task/settle; ym「yyyy-MM」; 同月重结 = 覆盖重算)。
 */
public record BaseTaskSettleRequest(@NotNull Long taskId, @NotBlank String ym) {
}
