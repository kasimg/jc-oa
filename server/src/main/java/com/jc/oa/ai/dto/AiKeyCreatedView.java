package com.jc.oa.ai.dto;

import java.time.LocalDateTime;

/**
 * 创建密钥响应: key = 明文 (仅此响应出现一次)。
 */
public record AiKeyCreatedView(Long id, String name, String key, LocalDateTime createdAt,
        LocalDateTime expiresAt) {
}
