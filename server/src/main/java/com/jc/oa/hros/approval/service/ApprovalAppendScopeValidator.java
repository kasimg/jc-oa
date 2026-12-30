package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 自选追加范围闸 (本刀; 红线 I24 多行规则外置): apply 时请求 approverUserIds / ccUserIds
 * 须分别落在树上 allowAppend 审批/抄送节点范围的并集内, 越界即拒 APR-1135/1136 并点名
 * (按请求队列序顿号连)。允许集单源 = {@link ApprovalAppendScopeQueryService#appendScopeOf}
 * (整树全部 allowAppend 节点并集, 不按命中分支收窄 —— 与 flowdef 读口下发同一份);
 * 该队列不限 (null) / 请求队列空 = 零新拒, 旧 route 链无流程树 = 不限。本闸只拦
 * 「选谁」, 不改 appendQueue 合并语义。
 */
@Component
@RequiredArgsConstructor
public class ApprovalAppendScopeValidator {

    private final ApprovalAppendScopeQueryService appendScopeQueryService;
    private final ApprovalQueryService queryService;

    /** 两队列各自越界闸 (审批先于抄送; 空队列/不限队列直接过) */
    public void check(Integer formType, List<Long> approverIds, List<Long> ccIds) {
        ApprovalAppendScopeQueryService.AppendScope scope = appendScopeQueryService.appendScopeOf(formType);
        if (scope == null) {
            return;
        }
        requireWithin(approverIds, scope.approverUserIds(),
                ApprovalErrorCode.APPEND_APPROVER_OUT_OF_SCOPE);
        requireWithin(ccIds, scope.ccUserIds(), ApprovalErrorCode.APPEND_CC_OUT_OF_SCOPE);
    }

    /** 请求队列逐 id 校验 (越界人名保请求序去重, 一次点名全部) */
    private void requireWithin(List<Long> queue, List<Long> allowed, ApprovalErrorCode error) {
        if (allowed == null) {
            return;
        }
        if (queue.isEmpty()) {
            return;
        }
        Set<Long> allowedSet = new HashSet<>(allowed);
        Set<String> outOfScope = new LinkedHashSet<>();
        for (Long id : queue) {
            if (!allowedSet.contains(id)) {
                outOfScope.add(displayNameOf(id));
            }
        }
        if (!outOfScope.isEmpty()) {
            throw error.of(String.join(ApprovalConstants.TEXT_NAME_LIST_SEP, outOfScope));
        }
    }

    /** 越界人显示名 (缺失折 id 串, 保证点名可定位) */
    private String displayNameOf(Long userId) {
        String name = queryService.nicknameOf(userId);
        return OaTexts.hasText(name) ? name : String.valueOf(userId);
    }
}