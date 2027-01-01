package com.jc.oa.report.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 确认请求: 按考勤组×周期标签; 兜底重算后有变化/有人还在放假将记漏交时, 先列出名单再点一次 ——
 * ackLeaveMiss / ackChanged = 用户已看过对应名单并确认。
 */
public record ReportSettleConfirmRequest(
        @NotBlank(message = "考勤组为必填") String groupId,
        @NotNull @Min(2000) @Max(2100) Integer year,
        @NotNull @Min(1) @Max(12) Integer month,
        Boolean ackLeaveMiss,
        Boolean ackChanged) {
}