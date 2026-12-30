package com.jc.oa.report.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 日报结算年月请求 (重算/确认/取消确认共用) */
public record ReportSettlePeriodRequest(
        @NotNull @Min(2000) @Max(2100) Integer year,
        @NotNull @Min(1) @Max(12) Integer month) {
}