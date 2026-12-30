package com.jc.oa.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 微调请求: 迟交/漏交各填「加减几次」(可负, 最少 0 在金额口径钳), 原因必填留痕 */
public record ReportSettleAdjustRequest(
        @NotBlank String rowId,
        Integer lateDelta,
        Integer missDelta,
        @NotBlank @Size(max = 500) String reason) {
}