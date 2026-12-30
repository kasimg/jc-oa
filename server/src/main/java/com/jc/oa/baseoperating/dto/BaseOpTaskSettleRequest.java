package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 基地经营任务月度量结请求 (POST /api/base-operating/tasks/settle)。
 */
public record BaseOpTaskSettleRequest(
        @NotNull Long taskId,
        @NotBlank String ym) {
}
