package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 基地薪酬按组×年月模板下载请求体（POST /api/base-operating/payroll/monthly/import-template）。
 */
public record BaseOperatingPayrollPeriodRequest(
        Long baseId,
        @NotBlank(message = "薪资配置组不能为空") String groupId,
        @NotNull(message = "年份不能为空") @Min(1970) @Max(2100) Integer year,
        @NotNull(message = "月份不能为空") @Min(1) @Max(12) Integer month) {
}
