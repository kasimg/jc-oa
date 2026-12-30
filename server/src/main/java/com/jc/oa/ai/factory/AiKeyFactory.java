package com.jc.oa.ai.factory;

import com.jc.oa.ai.entity.AiApiKeyEntity;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;

/**
 * AI 域实体初始化出口: 密钥行造行单点 (明文生成/摘要/有效期计算留写服务)。
 */
@Component
public class AiKeyFactory {

    /** 密钥行 (只存摘要; 明文不落库) */
    public AiApiKeyEntity newKey(Long userId, String name, String keyDigest, LocalDateTime expiresAt) {
        AiApiKeyEntity row = new AiApiKeyEntity();
        row.setUserId(userId);
        row.setName(name);
        row.setKeyDigest(keyDigest);
        row.setExpiresAt(expiresAt);
        return row;
    }
}
