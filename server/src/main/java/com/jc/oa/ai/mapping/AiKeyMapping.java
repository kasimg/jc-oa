package com.jc.oa.ai.mapping;

import com.jc.oa.ai.dto.AiKeyCreatedView;
import com.jc.oa.ai.dto.AiKeyView;
import com.jc.oa.ai.dto.AiMeView;
import com.jc.oa.ai.entity.AiApiKeyEntity;
import com.jc.oa.ai.mapper.AiUserRefMapper;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.security.LoginPrincipal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AI 域读映射单源: 密钥行 → 视图/认人结果的纯函数装配。
 */
public final class AiKeyMapping {

    private AiKeyMapping() {
    }

    /** 密钥行 → 列表视图 (不含明文与摘要) */
    public static AiKeyView viewOf(AiApiKeyEntity row) {
        return new AiKeyView(row.getId(), row.getName(), row.getCreatedAt(),
                row.getExpiresAt(), row.getLastUsedAt(), row.getRevokedAt());
    }

    /** 新建密钥行 → 含明文的创建响应 (明文仅此一次) */
    public static AiKeyCreatedView createdViewOf(AiApiKeyEntity row, String rawKey) {
        return new AiKeyCreatedView(row.getId(), row.getName(), rawKey, row.getCreatedAt(),
                row.getExpiresAt());
    }

    /** 认人行 + 密钥行 → 认人结果 */
    public static AiKeyPrincipal principalOf(AiUserRefMapper.UserRef user, AiApiKeyEntity row) {
        LoginPrincipal principal = new LoginPrincipal(user.id(), user.username(), user.nickname(),
                Boolean.TRUE.equals(user.mustChangePassword()));
        return new AiKeyPrincipal(principal, row.getId(), row.getName(), row.getExpiresAt());
    }

    /** 认人结果 + 当前角色键 + 业务时区当前时刻 → /me 视图 */
    public static AiMeView meViewOf(AiKeyPrincipal keyPrincipal, String roleKey, String serverTime) {
        LoginPrincipal user = keyPrincipal.principal();
        return new AiMeView(user.userId(), user.username(), user.nickname(), roleKey, serverTime,
                new AiMeView.Key(keyPrincipal.keyId(), keyPrincipal.keyName(),
                        keyPrincipal.expiresAt()));
    }

    /** 审计 params: 密钥拦截原因 → JSON 串 */
    public static String paramsBlocked(String reason) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("reason", reason);
        return OaJsonb.write(params);
    }
}
