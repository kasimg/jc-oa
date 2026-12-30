package com.jc.oa.msg.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.msg.mapper.MsgUserRefMapper;
import com.jc.oa.msg.notify.AudienceSource;
import com.jc.oa.msg.notify.NotifyConstants;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * INITIATOR 受众: 单据发起人。优先用业务事件给的 initiatorId (created_by),
 * 老数据缺 id 时按发起人显示名反查启用账号 —— 唯一命中照发; 命中多人 (昵称重名)
 * 无法判定真身, 记 warn 后一条不发 (宁可不发, 不发给无关的人)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InitiatorAudienceSource implements AudienceSource {

    private final MsgUserRefMapper userRefMapper;

    @Override
    public String code() {
        return NotifyConstants.AUDIENCE_INITIATOR;
    }

    @Override
    public List<Long> resolve(String param, Map<String, Object> scope) {
        Object id = scope.get(NotifyConstants.SCOPE_INITIATOR_ID);
        if (id instanceof Long userId) {
            return List.of(userId);
        }
        Object name = scope.get(NotifyConstants.SCOPE_INITIATOR_NAME);
        if (!OaTexts.hasText(OaTexts.text(name))) {
            return List.of();
        }
        List<Long> ids = userRefMapper.activeUserIdsByName(OaTexts.text(name));
        if (ids.size() > 1) {
            log.warn(NotifyConstants.WARN_AUDIENCE_AMBIGUOUS, OaTexts.text(name), ids.size());
            return List.of();
        }
        return ids;
    }
}
