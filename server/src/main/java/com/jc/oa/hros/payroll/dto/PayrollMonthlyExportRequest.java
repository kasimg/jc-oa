package com.jc.oa.hros.payroll.dto;

import com.jc.oa.hros.payroll.PayrollConstants;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 月度计薪单 Excel 导出请求体 (支持顶栏关键词 + 表头筛选/排序与主列表同口径对齐)。
 */
public record PayrollMonthlyExportRequest(
        @NotBlank(message = "薪资组 id 为必填") @Size(max = 20, message = "薪资组 id 过长") String groupId,
        @NotNull(message = "计薪年为必填") @Min(value = PayrollConstants.STAT_YEAR_MIN, message = "计薪年不合法")
        @Max(value = PayrollConstants.STAT_YEAR_MAX, message = "计薪年不合法") Integer year,
        @NotNull(message = "计薪月为必填") @Min(value = 1, message = "计薪月不合法")
        @Max(value = 12, message = "计薪月不合法") Integer month,
        String keyword,
        String colFilters,
        String sortKey,
        String sortDir) {
}
