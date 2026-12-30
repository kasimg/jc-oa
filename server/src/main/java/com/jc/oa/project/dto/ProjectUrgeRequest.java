package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/project/urge 请求体: 只写 change_log「催办」 (target=供应商编号),
 * urges 读侧现算, 幂等可重放 (契约 §5-B)。
 */
public record ProjectUrgeRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        @NotBlank(message = "供应商为必填") String sup) {
}
