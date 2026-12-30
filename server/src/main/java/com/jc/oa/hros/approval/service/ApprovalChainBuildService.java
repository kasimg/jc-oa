package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.enums.ApprovalDedupModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalEmptyNodeModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalSignModeEnum;
import com.jc.oa.hros.approval.factory.ApprovalFactory;
import com.jc.oa.hros.approval.util.ApprovalDurationUtils;
import com.jc.oa.hros.approval.service.ApprovalChainService.ChainContext;
import com.jc.oa.hros.approval.service.support.ApprovalChainSupport;
import com.jc.oa.hros.approval.service.support.ApprovalCustomCtrlSupport;
import com.jc.oa.hros.approval.util.ApprovalNodeParser.RouteNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 建链三分服务 (V163): 命中流程定义 = 树拉平叶物化 (flowDefId 留痕); 未命中定义回退
 * 路由 (折树过渡期并存, routeId 留痕); 都无 = 请求自选链兜底 (旧行为; 空链 APR-1072)。
 * 链物化/去重/抄送单源仍在 ApprovalChainService, 本类只管「走哪条链」的编排
 * (从 ChainService 拆出控文件长) + 链级审批人可用性闸 (F 刀, 落库前拒离职/停用审批人)。
 */
@Service
@RequiredArgsConstructor
public class ApprovalChainBuildService {

    private final ApprovalChainService chainService;
    private final ApprovalFactory factory;
    private final ApprovalRouteResolveService routeResolver;
    private final ApprovalFlowResolveService flowResolver;
    private final ApprovalAppendScopeValidator appendScopeValidator;
    private final ApprovalApproverAvailabilityValidator approverAvailabilityValidator;

    @Transactional(readOnly = true)
    public List<ApprovalStepEntity> buildChain(ApprovalFormEntity form, Long applicant,
            List<Long> choiceIds, List<Long> singleUserIds, List<Long> applicantCc) {
        Integer leaveType = leaveTypeOf(form);
        ApprovalFlowResolveService.FlowResolved flow = flowResolver.resolve(form.getFormType(),
                applicant, form.getDurationHours(), ApprovalDurationUtils.spanDays(form.getStartDate(),
                        form.getEndDate()), leaveType, form.getAmount());
        appendScopeValidator.check(form.getFormType(), choiceIds, applicantCc);
        List<ApprovalStepEntity> chain = flow != null
                ? buildFlowChain(form, flow, choiceIds, singleUserIds, applicantCc)
                : buildRouteChain(form, applicant, choiceIds, singleUserIds, applicantCc);
        List<ApprovalStepEntity> full = appendSelfCc(chain, form.getId(), applicantCc);
        approverAvailabilityValidator.requireChainAvailable(full);
        return full;
    }

    /**
     * 申请人自选抄送落链尾 cc 留痕行 (2026-10-29 补洞): 快照合并只写 cc_user_ids, 而跨过
     * 通知引擎只认 step 行 —— 自选抄送人原来任何路径都收不到「抄送 ·」站内信。统一在
     * 去重后的链尾补一档 cc 行 (已在链内 cc 行的人跳过, 与画布抄送并集去重同源);
     * 通知时机不变 (推进跨过时), 本方法只补「留痕载体」。
     */
    private List<ApprovalStepEntity> appendSelfCc(List<ApprovalStepEntity> chain, Long formId,
            List<Long> applicantCc) {
        if (applicantCc.isEmpty()) {
            return chain;
        }
        Set<Long> seen = new HashSet<>();
        for (ApprovalStepEntity s : chain) {
            if (Integer.valueOf(ApprovalNodeKindEnum.CC.code()).equals(s.getNodeKind())) {
                seen.add(s.getApproverUserId());
            }
        }
        int seq = 0;
        for (ApprovalStepEntity s : chain) {
            seq = Math.max(seq, s.getSeq() == null ? 0 : s.getSeq());
        }
        // 链尾 +1 起新档 (与 materialize 的 advance 同口径): 同档 cc 行会被跨过通知的
        // seq > fromSeq 过滤掉, 挂在审批人同档 = 通知永远不发
        seq = seq + 1;
        List<ApprovalStepEntity> merged = new ArrayList<>(chain);
        for (Long id : applicantCc) {
            if (seen.add(id)) {
                merged.add(factory.step(formId, seq, id,
                        ApprovalSignModeEnum.SEQUENCE.code(), ApprovalNodeKindEnum.CC.code()));
            }
        }
        return merged;
    }

    /** 定义树链: 叶序列物化 + 定义链级配置 + 抄送合并 + 去重 */
    private List<ApprovalStepEntity> buildFlowChain(ApprovalFormEntity form,
            ApprovalFlowResolveService.FlowResolved flow, List<Long> choiceIds,
            List<Long> singleUserIds, List<Long> applicantCc) {
        form.setFlowDefId(flow.def().getId());
        ChainContext ctx = new ChainContext(flow.applicantUserId(), flow.deptLeaderUserId(),
                flow.leaderUserChain(), flow.tagUserIds(), flow.deptTagUserIds(),
                flow.deptSubtreeUserIds(), flow.choiceTagUserIds(), flow.choiceDeptUserIds(),
                codeOr(flow.def().getDedupMode(), ApprovalDedupModeEnum.KEEP_ALL.code()),
                codeOr(flow.def().getEmptyNodeMode(), ApprovalEmptyNodeModeEnum.REJECT.code()),
                flow.roleUserIds());
        List<ApprovalStepEntity> chain = chainService.materialize(flow.leaves(), choiceIds,
                applicantCc, singleUserIds, ctx, form.getId());
        requireApprover(chain);
        mergeCc(form, flow.leaves(), choiceIds, ctx, applicantCc);
        return ApprovalChainSupport.dedupe(chain, ctx);
    }

    /** 旧路由链 (折树过渡期并存; route 全部退役后此路径自然死) */
    private List<ApprovalStepEntity> buildRouteChain(ApprovalFormEntity form, Long applicant,
            List<Long> choiceIds, List<Long> singleUserIds, List<Long> applicantCc) {
        ApprovalRouteResolveService.Resolved resolved = routeResolver.resolve(form.getFormType(),
                applicant, form.getDurationHours(), leaveTypeOf(form), form.getAmount());
        if (resolved == null) {
            if (choiceIds.isEmpty()) {
                throw ApprovalErrorCode.CHOICE_CHAIN_REQUIRED.of();
            }
            return ApprovalChainSupport.dedupe(factory.steps(choiceIds, form.getId()),
                    ApprovalChainSupport.resolvedContext(resolved));
        }
        form.setRouteId(resolved.route().getId());
        ChainContext ctx = ApprovalChainSupport.resolvedContext(resolved);
        List<ApprovalStepEntity> chain = chainService.materialize(resolved.nodes(), choiceIds,
                applicantCc, singleUserIds, ctx, form.getId());
        requireApprover(chain);
        mergeCc(form, resolved.nodes(), choiceIds, ctx, applicantCc);
        return ApprovalChainSupport.dedupe(chain, ctx);
    }

    /**
     * 假种求值折算 (条件维刀): 内置请假走顶层列; 自定义行走 ext.ctrls 快照 (k=leaveType,
     * 值即 hros_leave_type.code 数字串, 非数字折 null = 假种分支不命中走默认)。求值引擎
     * 不解析 ext (FlowResolveService 只吃折算值), 折算点收在本类。
     */
    private Integer leaveTypeOf(ApprovalFormEntity form) {
        if (form.getLeaveType() != null) {
            return form.getLeaveType();
        }
        String v = ApprovalCustomCtrlSupport.ctrlValue(form.getExt(),
                ApprovalConstants.CUSTOM_CONTROL_LEAVE_TYPE);
        if (v == null) {
            return null;
        }
        return OaTexts.intOr(OaTexts.text(OaTexts.trim(v)), null);
    }

    /** 链内至少一个审批行 (纯抄送链拒) */
    private void requireApprover(List<ApprovalStepEntity> chain) {
        if (chain.isEmpty()) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(
                    ApprovalConstants.TEXT_NODES_NO_APPROVER);
        }
    }

    /** 链级配置码兜底 (定义列 NOT NULL 有默认, 此兜底防手工数据 null) */
    private int codeOr(Integer code, int fallback) {
        return code == null ? fallback : code;
    }

    /** 抄送快照合并: 链内 cc 节点成员 (含 allowAppend 的配置 ∪ 自选) ∪ 申请人自选 (保序去重 ——
     *  LinkedHashSet 非 HashSet: 后者的迭代序不保插入序, 快照列会随机排) */
    private void mergeCc(ApprovalFormEntity form, List<RouteNode> leaves, List<Long> choiceIds,
            ChainContext ctx, List<Long> applicantCc) {
        Set<Long> seen = new LinkedHashSet<>(chainService.ccUserIds(leaves, choiceIds, applicantCc, ctx));
        seen.addAll(applicantCc);
        List<String> merged = new ArrayList<>();
        for (Long id : seen) {
            merged.add(String.valueOf(id));
        }
        form.setCcUserIds(OaJsonb.write(merged));
    }
}
