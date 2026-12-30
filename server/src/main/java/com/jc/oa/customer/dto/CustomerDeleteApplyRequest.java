package com.jc.oa.customer.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/customer/delete-apply 请求体: 客户 id (主档主键字符串) + 删除原因。
 * 删除原因必填由域 Validator 判 (CUS-0018, 空原因回域错误码不走参数校验失败, 照终止原因先例)。
 */
public record CustomerDeleteApplyRequest(
        @NotBlank(message = "客户 id 为必填") String id,
        String reason) {
}