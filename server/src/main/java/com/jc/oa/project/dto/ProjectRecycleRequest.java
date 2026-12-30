package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/project/recycle 请求体 (已收款 → 执行中 逆流转, 2026-12-18)。
 * reason 必填但不走 @NotBlank —— 空原因要回 PRJ-0069「回到执行中必须填原因」,
 * 不是参数校验失败 (照 terminate 先例)。
 */
public record ProjectRecycleRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        String reason) {
}