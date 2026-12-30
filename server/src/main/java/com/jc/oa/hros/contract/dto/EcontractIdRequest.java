package com.jc.oa.hros.contract.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 通用单 id 请求体 (解除用; id 字符串全局口径, 非数字折「查无」CON-1001)。 */
public record EcontractIdRequest(
        @NotBlank(message = "id 为必填") @Size(max = 20, message = "id 过长") String id) {
}
