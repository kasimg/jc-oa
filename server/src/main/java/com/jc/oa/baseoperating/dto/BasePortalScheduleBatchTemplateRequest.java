package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * POST /api/base-portal/schedules/batch-template 一键铺排本月请求（06 号工单）。
 */
public record BasePortalScheduleBatchTemplateRequest(
        @NotNull Long baseId,
        @NotBlank String ym,
        @NotBlank String templateKey,
        List<Long> userIds) {
}
