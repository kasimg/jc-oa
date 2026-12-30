package com.jc.oa.ai.service;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.entity.AiApiKeyEntity;
import com.jc.oa.ai.mapper.AiUserRefMapper;
import com.jc.oa.common.base.OaTime;
import org.springframework.stereotype.Component;

/**
 * AI 认人与密钥规则唯一载体: 密钥可用性 (未撤销且未过期) / 账号可认证性 (存在/未删/启用/内部)
 * / 有效期档位; Service 内只留取行与委托。
 */
@Component
public class AiKeyValidator {

    /** 密钥行可用: 未撤销且 expires_at > now */
    public boolean usable(AiApiKeyEntity row) {
        return row != null && row.getRevokedAt() == null
                && row.getExpiresAt() != null && row.getExpiresAt().isAfter(OaTime.now());
    }

    /** 账号可认证: 存在、未删、启用、内部员工 */
    public boolean authenticatable(AiUserRefMapper.UserRef user) {
        return user != null && !Boolean.TRUE.equals(user.deleted())
                && Integer.valueOf(AiConstants.USER_STATUS_ENABLED).equals(user.status())
                && Integer.valueOf(AiConstants.USER_TYPE_INTERNAL).equals(user.userType());
    }

    /** 有效期必须命中档位 (30/90/180/365), 否则 AI-0005 */
    public void requireValidTtl(Integer ttlDays) {
        if (ttlDays == null || !AiConstants.TTL_DAYS.contains(ttlDays)) {
            throw AiErrorCode.TTL_INVALID.of();
        }
    }

    /** 密钥创建者必须是启用内部员工账号 (会话主体), 否则 AI-0007 */
    public void requireInternal(AiUserRefMapper.UserRef user) {
        if (!authenticatable(user)) {
            throw AiErrorCode.INTERNAL_ONLY.of();
        }
    }
}
