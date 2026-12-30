package com.jc.oa.ai.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 撤销密钥入参 (POST /api/aiKeys/revoke): 只认密钥 id, 主体恒取会话 userId。
 */
public record AiKeyRevokeRequest(@NotNull Long id) {
}
