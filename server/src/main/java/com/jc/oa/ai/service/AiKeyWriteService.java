package com.jc.oa.ai.service;

import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiKeyCreatedView;
import com.jc.oa.ai.entity.AiApiKeyEntity;
import com.jc.oa.ai.factory.AiKeyFactory;
import com.jc.oa.ai.mapper.AiApiKeyMapper;
import com.jc.oa.ai.mapping.AiKeyMapping;
import com.jc.oa.ai.mapper.AiUserRefMapper;
import com.jc.oa.ai.util.AiKeyUtils;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.DupKeyGuard;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 个人密钥写服务: 创建 (明文仅返回一次, 表内只存摘要) / 撤销 (幂等, 只动本人行) / 刷新最近使用。
 */
@Transactional
@Service
@RequiredArgsConstructor
public class AiKeyWriteService {

    private final AiApiKeyMapper keyMapper;
    private final AiUserRefMapper userRefs;
    private final AiKeyValidator validator;
    private final AiKeyFactory keyFactory;

    /** 创建密钥: 返回含明文的视图 (仅此一次) */
    public AiKeyCreatedView create(Long userId, String name, Integer ttlDays) {
        validator.requireInternal(userRefs.userOf(userId));
        validator.requireValidTtl(ttlDays);
        String rawKey = AiKeyUtils.newRawKey();
        AiApiKeyEntity row = keyFactory.newKey(userId, name, AiKeyUtils.digest(rawKey),
                OaTime.now().plusDays(ttlDays));
        DupKeyGuard.guard(() -> keyMapper.insert(row), AiErrorCode.DUP_UKS);
        return AiKeyMapping.createdViewOf(row, rawKey);
    }

    /** 撤销本人密钥 (查无或非本人 → AI-0006; 已撤销幂等返回) */
    public void revoke(Long userId, Long id) {
        AiApiKeyEntity row = AiErrorCode.KEY_NOT_FOUND.require(keyMapper.selectOne(
                Wrappers.<AiApiKeyEntity>lambdaQuery()
                        .eq(AiApiKeyEntity::getId, id)
                        .eq(AiApiKeyEntity::getUserId, userId)));
        if (row.getRevokedAt() != null) {
            return;
        }
        row.setRevokedAt(OaTime.now());
        keyMapper.updateById(row);
    }

    /** 认人成功刷新最近使用时刻 */
    public void touchLastUsed(Long id) {
        keyMapper.update(null, Wrappers.<AiApiKeyEntity>lambdaUpdate()
                .eq(AiApiKeyEntity::getId, id)
                .set(AiApiKeyEntity::getLastUsedAt, OaTime.now()));
    }
}
