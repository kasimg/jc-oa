package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;

/** 基地考勤月报导出请求（POST /api/base-operating/attendance/monthly/export）。 */
public record BaseOperatingMonthlyExportRequest(
        Long baseId,
        @NotBlank(message = "年份为必填") String year,
        @NotBlank(message = "月份为必填") String month,
        String groupId,
        Boolean hasException) {
}
