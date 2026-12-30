package com.jc.oa.hros.payroll.dto;

import com.jc.oa.hros.payroll.PayrollConstants;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 工资条批创建请求 (年×月, 从该月全部已确认单生成; 批名按月自拟)。 */
public record PayrollSlipBatchCreateRequest(
        @NotNull(message = "统计年为必填") @Min(value = PayrollConstants.STAT_YEAR_MIN, message = "统计年不合法")
        @Max(value = PayrollConstants.STAT_YEAR_MAX, message = "统计年不合法") Integer statYear,
        @NotNull(message = "统计月为必填") @Min(value = 1, message = "统计月不合法")
        @Max(value = 12, message = "统计月不合法") Integer statMonth,
        @Size(max = 200, message = "备注过长") String remark) {
}
