package com.jc.oa.hros.approval.service;

import com.jc.oa.hros.approval.ApprovalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 发起人范围闸 (审批流设计器刀3; 红线 I 节 24 多行规则外置): 用户直投口 (HTTP apply /
 * 重提) 校验 —— 该型默认流程树首发起申请节点未命中当前操作人即拒 APR-1094。
 * 判定口径单源在 {@link ApprovalFlowResolveService} (无节点 / values 空 = 放行;
 * 三型复用 {@code initiatorHit})。跨域受控发起 (ApprovalApplyWriteService 链) 不过本闸。
 */
@Component
@RequiredArgsConstructor
public class ApprovalInitiatorScopeValidator {

    private final ApprovalFlowResolveService flowResolveService;
    private final ApprovalQueryService queryService;

    /** 当前操作人准入闸: 未命中即抛 APR-1094 */
    public void checkCurrentUserAllowed(Integer formType) {
        ApprovalFlowResolveService.InitiatorScope scope =
                flowResolveService.initiatorScopeOf(formType);
        if (!flowResolveService.initiatorAllowed(scope, queryService.currentUserId())) {
            throw ApprovalErrorCode.INITIATOR_NOT_OPEN.of();
        }
    }
}
