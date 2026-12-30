package com.jc.oa.settle.service;

import com.jc.oa.msg.notify.AudienceSource;
import com.jc.oa.msg.notify.NotifyConstants;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * BIZ_OWNER 受众: 项目商务负责人中可投递的启用账号 —— 判定单源
 * {@link SettleBizApproveGate#resolvableOwnerIds} (与审批资格/发起闸同一名单同一反查, 永不分叉)。
 */
@Component
@RequiredArgsConstructor
public class SettleBizOwnerAudienceSource implements AudienceSource {

    private final SettleBizApproveGate bizGate;

    @Override
    public String code() {
        return NotifyConstants.AUDIENCE_BIZ_OWNER;
    }

    @Override
    public List<Long> resolve(String param, Map<String, Object> scope) {
        Object projectId = scope.get(NotifyConstants.SCOPE_PROJECT_ID);
        return projectId instanceof Long id ? bizGate.resolvableOwnerIds(id) : List.of();
    }
}
