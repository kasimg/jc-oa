package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/project/terminate 请求体。reason 必填但不走 @NotBlank —— 空原因要回
 * PRJ-0003「终止必须填原因」(契约 §2 错误码), 不是参数校验失败。
 */
public record ProjectTerminateRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        String reason) {
}
