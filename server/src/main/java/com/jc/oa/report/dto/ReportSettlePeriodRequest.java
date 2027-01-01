package com.jc.oa.report.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 日报结算请求 (重算/确认/取消确认共用; V478 起按考勤组×周期标签独立) */
public record ReportSettlePeriodRequest(
        @NotBlank(message = "考勤组为必填") String groupId,
        @NotNull @Min(2000) @Max(2100) Integer year,
        @NotNull @Min(1) @Max(12) Integer month) {
}