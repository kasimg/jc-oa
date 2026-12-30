package com.jc.oa.ai.security;

/**
 * AI 密钥认人接口 (实现落在 service 包 AiKeyAuthSource)。
 */
public interface AiKeySource {

    /**
     * 按明文密钥认人。
     *
     * @param rawKey 明文密钥
     * @return 认人结果; 无效 (形不合/查无/过期/撤销/账号不可用) 返回 null
     */
    AiKeyPrincipal authenticate(String rawKey);
}
