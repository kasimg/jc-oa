package com.jc.oa.ai.service;

import com.jc.oa.ai.dto.AiKeyListView;
import com.jc.oa.ai.dto.AiKeyView;
import com.jc.oa.ai.dto.AiMeView;
import com.jc.oa.ai.entity.AiApiKeyEntity;
import com.jc.oa.ai.mapper.AiApiKeyMapper;
import com.jc.oa.ai.mapping.AiKeyMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.RoleViewSource;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 密钥读服务: 本人密钥列表 / AI 口身份视图。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AiKeyQueryService {

    private final AiApiKeyMapper keyMapper;
    private final RoleViewSource roleViews;

    /** 本人密钥列表 (createdAt DESC, id DESC) */
    public AiKeyListView listMine(Long userId) {
        List<AiKeyView> keys = keyMapper.selectList(Wrappers.<AiApiKeyEntity>lambdaQuery()
                        .eq(AiApiKeyEntity::getUserId, userId)
                        .orderByDesc(AiApiKeyEntity::getCreatedAt)
                        .orderByDesc(AiApiKeyEntity::getId))
                .stream()
                .map(AiKeyMapping::viewOf)
                .toList();
        return new AiKeyListView(keys);
    }

    /** GET /api/ai/v1/me: 密钥所属账号 + 当前密钥 + 业务时区当前时刻 */
    public AiMeView me(AiKeyPrincipal keyPrincipal) {
        return AiKeyMapping.meViewOf(keyPrincipal, roleViews.current().roleKey(),
                OaTime.now().format(OaTime.DATE_TIME));
    }
}
