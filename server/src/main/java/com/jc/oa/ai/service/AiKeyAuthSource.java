package com.jc.oa.ai.service;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.entity.AiApiKeyEntity;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.mapper.AiApiKeyMapper;
import com.jc.oa.ai.mapper.AiUserRefMapper;
import com.jc.oa.ai.mapping.AiKeyMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.ai.security.AiKeySource;
import com.jc.oa.ai.util.AiKeyUtils;
import com.jc.oa.common.base.OaTime;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * AI 密钥认人实现 (唯一出口): 摘要查行 → 密钥可用 → 账号可认证 → 刷新最近使用 → 组认人结果;
 * 已撤销/过期密钥与不可用账号拦截按实际员工与密钥行留审计 (ticket 10)。
 */
@Service
@RequiredArgsConstructor
public class AiKeyAuthSource implements AiKeySource {

    private final AiApiKeyMapper keyMapper;
    private final AiUserRefMapper userRefs;
    private final AiKeyValidator validator;
    private final AiKeyWriteService keyWriteService;
    private final AiAuditService audit;

    @Override
    public AiKeyPrincipal authenticate(String rawKey) {
        AiApiKeyEntity row = keyMapper.selectOne(Wrappers.<AiApiKeyEntity>lambdaQuery()
                .eq(AiApiKeyEntity::getKeyDigest, AiKeyUtils.digest(rawKey)));
        if (row == null) {
            return null;
        }
        if (!validator.usable(row)) {
            block(row, blockedReason(row));
            return null;
        }
        AiUserRefMapper.UserRef user = userRefs.userOf(row.getUserId());
        if (!validator.authenticatable(user)) {
            block(row, "account_unavailable");
            return null;
        }
        keyWriteService.touchLastUsed(row.getId());
        return AiKeyMapping.principalOf(user, row);
    }

    private void block(AiApiKeyEntity row, String reason) {
        audit.record(row.getUserId(), row.getId(), AiConstants.OP_KEY_BLOCKED,
                AiKeyMapping.paramsBlocked(reason), AiStatusEnum.FORBIDDEN.name(),
                AiErrorCode.UNAUTHORIZED.code(), AiErrorCode.UNAUTHORIZED.message(), List.of());
    }

    private static String blockedReason(AiApiKeyEntity row) {
        if (row.getRevokedAt() != null) {
            return "revoked";
        }
        return row.getExpiresAt() == null || !row.getExpiresAt().isAfter(OaTime.now())
                ? "expired" : "unusable";
    }
}
