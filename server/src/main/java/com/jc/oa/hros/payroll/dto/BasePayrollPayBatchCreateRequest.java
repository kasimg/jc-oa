package com.jc.oa.hros.payroll.dto;

import com.jc.oa.hros.payroll.PayrollConstants;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 基地工资发放批创建请求 (V467 ticket 09: 支持灵活选人/按组快选 + 自定义或自动批名). */
public record BasePayrollPayBatchCreateRequest(
        Long baseId,
        @NotNull(message = "发放年为必填") @Min(PayrollConstants.STAT_YEAR_MIN) @Max(PayrollConstants.STAT_YEAR_MAX)
        Integer statYear,
        @NotNull(message = "发放月为必填") @Min(1) @Max(12) Integer statMonth,
        @Size(max = 50, message = "批次名称不能超过 50 个字符") String name,
        List<String> employeeIds,
        @Size(max = 200, message = "备注不能超过 200 字") String remark) {
}
