package com.jc.oa.ai.dto;

import com.jc.oa.ai.AiConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 创建密钥入参 (POST /api/aiKeys/create): 名称必填 ≤50 字, 有效期必选档位。
 */
public record AiKeyCreateRequest(@NotBlank @Size(max = AiConstants.NAME_MAX) String name,
        @NotNull Integer ttlDays) {
}
