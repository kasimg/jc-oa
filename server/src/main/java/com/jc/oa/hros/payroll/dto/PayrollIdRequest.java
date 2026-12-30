package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 通用单 id 请求体 (项目/模板/组删除与 toggle; id 字符串全局口径, 非数字折「查无」)。 */
public record PayrollIdRequest(
        @NotBlank(message = "id 为必填") @Size(max = 20, message = "id 过长") String id) {
}
