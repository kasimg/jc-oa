package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 基地工资发放批出纳确认实际发放请求 (V467 ticket 09: 需填用户指定的实际发放日期). */
public record BasePayrollConfirmPayRequest(
        Long baseId,
        @NotBlank(message = "发放批 id 不能为空") @Size(max = 20, message = "发放批 id 过长") String id,
        @NotBlank(message = "请填写实际发放日期") @Size(max = 20, message = "实际发放日期过长") String payDate) {
}
