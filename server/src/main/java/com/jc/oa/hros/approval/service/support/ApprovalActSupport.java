package com.jc.oa.hros.approval.service.support;

import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.enums.ApprovalNodeKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalStatusEnum;
import com.jc.oa.hros.approval.mapper.ApprovalFormMapper;
import com.jc.oa.hros.approval.service.ApprovalQueryService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.List;

/**
 * 单据动作公共闸 (纯静态件, 单据级/节点级写服共用): 可动作闸 / 审批中闸 / 当前应处理人闸 /
 * seq 指针双写。闸序 = 存在 → 审批中 → 指针非空 → 我是当前节点未处理审批行
 * (APR-1030, admin 不豁免); 指针双写口径: 单人节点写 current_step_id/current_approver_user_id,
 * 多人节点双清 (旧查询兼容, 推进/转交同款)。
 */
public final class ApprovalActSupport {

    private ApprovalActSupport() {
    }

    /** 单据可动作闸 (存在 + 审批中); id 解析/查询走 QueryService 单源 */
    public static ApprovalFormEntity requireActionable(ApprovalQueryService queryService,
            String rawId) {
        ApprovalFormEntity form = ApprovalErrorCode.FORM_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(rawId)));
        requireRunning(form);
        return form;
    }

    /** 单据可动作闸 (行锁版: 事务内先 SELECT ... FOR UPDATE 锁主行再复核审批中) */
    public static ApprovalFormEntity requireActionableForUpdate(ApprovalFormMapper formMapper,
            String rawId) {
        Long id = OrgIdUtils.parseOrNull(rawId);
        ApprovalFormEntity form = ApprovalErrorCode.FORM_NOT_FOUND.require(
                id == null ? null : formMapper.selectByIdForUpdate(id));
        requireRunning(form);
        return form;
    }

    /** 审批中闸 (终局后一切动作拒 APR-1032) */
    public static void requireRunning(ApprovalFormEntity form) {
        if (ApprovalStatusEnum.ofCode(form.getStatus()) != ApprovalStatusEnum.RUNNING) {
            throw ApprovalErrorCode.FORM_NOT_RUNNING.of(ApprovalStatusEnum.textOf(form.getStatus()));
        }
    }

    /**
     * 当前应处理人闸 (V145 节点式): me ∈ current_seq 的未处理审批行; 或签/会签同人语义由
     * sign_mode 分流。越权 APR-1030, 指针脏 APR-1031, 已处理 APR-1031 兜底。
     */
    public static ApprovalStepEntity requireCurrentApprover(ApprovalFormEntity form,
            List<ApprovalStepEntity> chain, Long me) {
        requireRunning(form);
        if (form.getCurrentSeq() == null) {
            throw ApprovalErrorCode.STEP_ALREADY_ACTED.of();
        }
        return chain.stream()
                .filter(s -> s.getNodeKind() != null
                        && s.getNodeKind() == ApprovalNodeKindEnum.APPROVER.code())
                .filter(s -> Integer.valueOf(form.getCurrentSeq()).equals(s.getSeq()))
                .filter(s -> s.getAction() == null)
                .filter(s -> me != null && me.equals(s.getApproverUserId()))
                .findFirst()
                .orElseThrow(ApprovalErrorCode.NOT_CURRENT_APPROVER::of);
    }

    /** seq → 指针双写 (current_step_id/current_approver_user_id 旧查询兼容; 多人节点置 null) */
    public static void pointerToSeq(ApprovalFormEntity form, List<ApprovalStepEntity> chain,
            Integer seq) {
        List<ApprovalStepEntity> at = chain.stream()
                .filter(s -> s.getSeq().equals(seq)
                        && s.getNodeKind() == ApprovalNodeKindEnum.APPROVER.code())
                .toList();
        if (at.size() == 1) {
            form.setCurrentStepId(at.get(0).getId());
            form.setCurrentApproverUserId(at.get(0).getApproverUserId());
        } else {
            form.setCurrentStepId(null);
            form.setCurrentApproverUserId(null);
        }
    }
}
