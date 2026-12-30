package com.jc.oa.ai.dto;

import java.time.LocalDateTime;

/**
 * 密钥记录视图 (列表/管理面), 不含明文与摘要。
 */
public record AiKeyView(Long id, String name, LocalDateTime createdAt, LocalDateTime expiresAt,
        LocalDateTime lastUsedAt, LocalDateTime revokedAt) {
}
