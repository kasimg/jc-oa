package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 门户工资条异议提交请求 (行 id + 异议内容; 内容非空闸 SAL-1092)。 */
public record PayrollSelfSlipFeedbackRequest(
        @NotBlank(message = "id 为必填") @Size(max = 20, message = "id 过长") String id,
        @NotBlank(message = "异议内容为必填") @Size(max = 500, message = "异议内容过长") String feedbackText) {
}
