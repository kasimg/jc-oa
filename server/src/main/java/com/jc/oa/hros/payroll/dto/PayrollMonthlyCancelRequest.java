package com.jc.oa.hros.payroll.dto;

import com.jc.oa.hros.payroll.PayrollConstants;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/payroll/monthly/cancel-confirm 请求体 (V292 第二刀 D21): 组×年月 + 解封理由/通知勾选。
 * reason/notifyAck 仅当月该组已有发给本组员工的工资条时必填 (服务端闸 SAL-1136), 平时可不传;
 * 独立性: 单独 DTO 不污染 calculate/confirm 的 {@link PayrollMonthlyPeriodRequest} 契约。
 */
public record PayrollMonthlyCancelRequest(
        @NotBlank(message = "薪资组 id 为必填") @Size(max = 20, message = "薪资组 id 过长") String groupId,
        @NotNull(message = "计薪年为必填") @Min(value = PayrollConstants.STAT_YEAR_MIN, message = "计薪年不合法")
        @Max(value = PayrollConstants.STAT_YEAR_MAX, message = "计薪年不合法") Integer year,
        @NotNull(message = "计薪月为必填") @Min(value = 1, message = "计薪月不合法")
        @Max(value = 12, message = "计薪月不合法") Integer month,
        @Size(max = 200, message = "解封理由过长") String reason,
        Boolean notifyAck) {
}