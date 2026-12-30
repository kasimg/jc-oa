package com.jc.oa.hros.payroll.dto;

import com.jc.oa.hros.payroll.PayrollConstants;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 报表导出请求 (年必填; 月 0 = 不限月/全年, 1~12 = 指定月)。 */
public record PayrollReportPeriodRequest(
        @NotNull(message = "统计年为必填") @Min(value = PayrollConstants.STAT_YEAR_MIN, message = "统计年不合法")
        @Max(value = PayrollConstants.STAT_YEAR_MAX, message = "统计年不合法") Integer year,
        @Min(value = 0, message = "统计月不合法") @Max(value = 12, message = "统计月不合法") Integer month) {
}
