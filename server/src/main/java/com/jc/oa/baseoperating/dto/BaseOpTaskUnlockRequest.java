package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 基地经营任务月度量结解锁请求 (POST /api/base-operating/tasks/unlock)。
 */
public record BaseOpTaskUnlockRequest(
        @NotNull Long taskId,
        @NotBlank String ym,
        @Size(max = 500) String reason) {
}
