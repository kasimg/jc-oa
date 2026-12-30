package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 基地薪酬批次 id 请求体 (携带可选 baseId 供防篡改一致性校验). */
public record BasePayrollBatchIdRequest(
        Long baseId,
        @NotBlank(message = "批次 id 不能为空") @Size(max = 20, message = "批次 id 过长") String id) {
}
