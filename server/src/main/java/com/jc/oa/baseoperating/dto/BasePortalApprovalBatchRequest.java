package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 统一审批台批量审批请求 DTO（产量审批 / 任务审批共用）。
 */
public record BasePortalApprovalBatchRequest(
        @NotNull Long baseId,
        @NotEmpty List<Long> ids,
        @NotBlank String action,
        String reason) {
}
