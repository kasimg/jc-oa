package com.jc.oa.ai.security;

import com.jc.oa.common.security.LoginPrincipal;
import java.time.LocalDateTime;

/**
 * 认人结果: 密钥所属账号主体 + 当前密钥信息; 挂请求属性 {@code ai.keyPrincipal}。
 */
public record AiKeyPrincipal(LoginPrincipal principal, Long keyId, String keyName,
        LocalDateTime expiresAt) {
}
