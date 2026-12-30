package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 删除基地项目绩效规则请求体 (V465 ticket 08).
 */
public record BasePerfRuleDeleteRequest(
        @NotBlank(message = "id 为必填") @Size(max = 20, message = "id 过长") String id,
        @Size(max = 500, message = "删除说明过长") String reason) {
}
