package com.jc.oa.ai.dto;

import java.time.LocalDateTime;

/**
 * AI 身份验证响应 (GET /api/ai/v1/me): 密钥所属真实账号 + 当前密钥信息。
 */
public record AiMeView(Long userId, String username, String nickname, String roleKey,
        String serverTime, Key key) {

    /** 当前密钥展示信息 */
    public record Key(Long id, String keyName, LocalDateTime expiresAt) {
    }
}
