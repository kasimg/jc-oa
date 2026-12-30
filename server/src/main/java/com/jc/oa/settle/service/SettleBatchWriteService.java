package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.service.ProjectAccountingWriteService;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleApplyView;
import com.jc.oa.settle.dto.SettleDraftSubmitRequest;
import com.jc.oa.settle.dto.SettleIdRequest;
import com.jc.oa.settle.dto.SettlePassRequest;
import com.jc.oa.settle.dto.SettleRejectRequest;
import com.jc.oa.settle.dto.SettleResubmitItemRequest;
import com.jc.oa.settle.dto.SettleResubmitRequest;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.factory.SettleFactory;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleApplyStepMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.project.service.ProjectCrossWriteService;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 结算申请整批流转动作体: 任一单号触发、作用于整批、返回锚行聚合。
 * 规则闸全在 {@link SettleApplyValidator} / 既有 Gate, 本类只做组装与落库;
 * 入口已 {@link SettleApplyValidator#lockBatch} 锁批并校验 status/version 一致。
 */
@Service
@RequiredArgsConstructor
public class SettleBatchWriteService {

    private static final String WITHDRAW_EVENT = "WITHDRAW";
    private final SettleApplyMapper applyMapper;
    private final SettleApplyStepMapper stepMapper;
    private final SettleApplyValidator validator;
    private final SettleApplyGuardValidator guardValidator;
    private final SettleResubmitValidator resubmitValidator;
    private final SettleSupplierRejectValidator supplierRejectValidator;
    private final SettleBizApproveGate bizGate;
    private final SettleWhoGuard who;
    private final SettleFactory factory;
    private final SettleApplyNotifier notifier;
    private final SettleQueryService queryService;
    private final SettleEntryValidator entryGate;
    private final SettleApplyEditWriter editWriter;
    private final SettleTrailWriter trailWriter;
    private final ProjectAccountingWriteService accounting;
    private final SettlePricingHistoryHook pricingHistoryHook;
    private final ProjectCrossWriteService projectWindow;

    /** /pass: 链上态整批推进; 待供应商确认态只记本行标记, 全批确认后才整批进 3 */
    @Transactional
    public SettleApplyView pass(List<SettleApplyEntity> rows, SettlePassRequest req) {
        SettleApplyEntity anchor = anchorOf(rows, req.id());
        String[] nodeRole = SettleMapping.NODE_ROLE.get(anchor.getStatus());
        validator.checkOnChainState(nodeRole);
        validator.checkNodeIdentity(anchor);
        String note = trim(req.note());
        return Integer.valueOf(SettleConstants.APPLY_STATUS_SUP).equals(anchor.getStatus())
                ? supplierConfirm(rows, anchor, req.who(), note)
                : advance(rows, anchor, nodeRole, req.who(), note);
    }

    /** /reject: 意见必填; 整批回已回退 ver+1, remark/reject_note 同份, 代表行一条驳回通知。
     *  链外「已结算」也放行 (已结算后驳回): 批内已挂在用结算单即拒, 留痕节点名「财务驳回」 */
    @Transactional
    public SettleApplyView reject(List<SettleApplyEntity> rows, SettleRejectRequest req) {
        SettleApplyEntity anchor = anchorOf(rows, req.id());
        supplierRejectValidator.check(anchor);
        guardValidator.checkRejectable(anchor);
        validator.checkRejectNote(req.note());
        boolean settled = Integer.valueOf(SettleConstants.APPLY_STATUS_SETTLED).equals(anchor.getStatus());
        String[] nodeRole = settled
                ? new String[] {SettleConstants.NODE_FIN_REJECT, SettleConstants.FINANCE}
                : SettleMapping.NODE_ROLE.get(anchor.getStatus());
        validator.checkOnChainState(nodeRole);
        if (settled) {
            entryGate.checkSettledUnbound(rows);
        }
        String operator = who.checked(req.who(), anchor.getSupplierId());
        String note = trim(req.note());
        int version = anchor.getVersion() + 1;
        for (SettleApplyEntity row : rows) {
            stepMapper.insert(factory.step(row.getId(), version, nodeRole[0], 3, operator, note));
            updateReject(row.getId(), version, note);
            pricingHistoryHook.recordApplyStatus(row, SettleConstants.APPLY_STATUS_RETURNED,
                    "REJECT", note, version);
        }
        trailWriter.applyBatchStatus(rows, version, SettleConstants.APPLY_STATUS_RETURNED, "REJECT", note, OaTime.today());
        notifier.rejectedBatch(rows, nodeRole[0], note);
        if (settled) {
            recomputeProjects(rows, ProjectAccountingConstants.TRIGGER_SUPPLIER_REJECT);
        }
        return queryService.applyRowOf(anchor.getId());
    }

    /** /resubmit: 整批 6/0 → 待商务 + 发起闸; 本轮修改逐行落库; attachments 非 null 整批同份覆盖 */
    @Transactional
    public SettleApplyView resubmit(List<SettleApplyEntity> rows, SettleResubmitRequest req) {
        SettleApplyEntity anchor = anchorOf(rows, req.id());
        validator.checkResubmitState(anchor);
        rows.forEach(validator::checkDraftOwner);
        validator.checkTouchableProject(anchor.getProjectId());
        bizGate.requireOwnerForCreate(anchor.getProjectId());
        List<SettleResubmitItemRequest> edits = resubmitValidator.edits(rows, anchor, req);
        entryGate.checkResubmit(rows, edits);
        recordSubmitted(rows);
        if (req.attachments() != null) {
            validator.attachments(req.attachments());
            String json = factory.attachFilesJson(req.attachments());
            rows.forEach(row -> setAttachFiles(row.getId(), json));
        }
        int version = anchor.getVersion();
        String operator = SettleSession.currentName();
        for (SettleApplyEntity row : rows) {
            SettleResubmitItemRequest edit = edits.stream()
                    .filter(e -> row.getCode().equals(e.id())).findFirst().orElse(null);
            if (edit != null) {
                editWriter.applyEdit(row, edit);
            } else {
                editWriter.requireDbLinesPriced(row.getId());
            }
            stepMapper.insert(factory.step(row.getId(), version, SettleConstants.PM_SUBMIT, 5, operator,
                    SettleConstants.LOG_RESUBMIT));
            updateStatus(row.getId(), 1, null);
            pricingHistoryHook.recordApplyStatus(row, 1, "RESUBMIT", SettleConstants.LOG_RESUBMIT);
            notifier.submitted(row);
        }
        trailWriter.applyBatchStatus(rows, version, 1, "SUBMIT", SettleConstants.LOG_RESUBMIT, OaTime.today());
        return queryService.applyRowOf(anchor.getId());
    }

    /** /withdraw: 仅待商务且发起人本人, 整批回草稿 */
    @Transactional
    public SettleApplyView withdraw(List<SettleApplyEntity> rows, SettleIdRequest req) {
        SettleApplyEntity anchor = anchorOf(rows, req.id());
        validator.checkTouchableProject(anchor.getProjectId());
        rows.forEach(validator::checkWithdrawable);
        int version = anchor.getVersion();
        String operator = SettleSession.currentName();
        for (SettleApplyEntity row : rows) {
            stepMapper.insert(factory.step(row.getId(), version, SettleConstants.LOG_WITHDRAW, 4, operator,
                    SettleConstants.LOG_WITHDRAW_NOTE));
            updateStatus(row.getId(), 0, null);
            pricingHistoryHook.recordApplyStatus(row, 0, WITHDRAW_EVENT, SettleConstants.LOG_WITHDRAW_NOTE);
        }
        trailWriter.applyBatchStatus(rows, version, 0, WITHDRAW_EVENT, SettleConstants.LOG_WITHDRAW_NOTE, OaTime.today());
        return queryService.applyRowOf(anchor.getId());
    }

    /** /draft-submit: 整批草稿 → 待商务 + 发起闸; 按行提交通知 */
    @Transactional
    public SettleApplyView draftSubmit(List<SettleApplyEntity> rows, SettleDraftSubmitRequest req) {
        SettleApplyEntity anchor = anchorOf(rows, req.id());
        validator.checkDraftState(anchor);
        rows.forEach(validator::checkDraftOwner);
        validator.checkTouchableProject(anchor.getProjectId());
        bizGate.requireOwnerForCreate(anchor.getProjectId());
        entryGate.checkDraftSubmit(rows);
        recordSubmitted(rows);
        int version = anchor.getVersion();
        for (SettleApplyEntity row : rows) {
            editWriter.requireDbLinesPriced(row.getId());
            stepMapper.insert(factory.step(row.getId(), version, SettleConstants.PM_SUBMIT, 1,
                    row.getInitiatorName(), text(row.getRemark())));
            updateStatus(row.getId(), 1, null);
            pricingHistoryHook.recordApplyStatus(row, 1, "DRAFT_SUBMIT", text(row.getRemark()));
            notifier.submitted(row);
        }
        trailWriter.applyBatchStatus(rows, version, 1, "SUBMIT", text(anchor.getRemark()), OaTime.today());
        return queryService.applyRowOf(anchor.getId());
    }

    /** /withdraw-batch: 并集逐行过撤回闸, 同事务全或无, 回实际影响行数 */
    @Transactional
    public int withdrawBatch(List<SettleApplyEntity> rows) {
        for (SettleApplyEntity row : rows) {
            validator.checkTouchableProject(row.getProjectId());
            validator.checkWithdrawable(row);
        }
        for (SettleApplyEntity row : rows) {
            stepMapper.insert(factory.step(row.getId(), row.getVersion(), SettleConstants.LOG_WITHDRAW, 4,
                    SettleSession.currentName(), SettleConstants.LOG_WITHDRAW_NOTE));
            updateStatus(row.getId(), 0, null);
            pricingHistoryHook.recordApplyStatus(row, 0, WITHDRAW_EVENT, SettleConstants.LOG_WITHDRAW_NOTE);
            trailWriter.applyStatus(row, row.getVersion(), row.getStatus(), 0, WITHDRAW_EVENT, SettleConstants.LOG_WITHDRAW_NOTE, OaTime.today());
        }
        return rows.size();
    }

    /** 待供应商确认态: 锚行已确认幂等返回; 否则记本行留痕, 全批确认才整批进 3 并通知总经办 */
    private SettleApplyView supplierConfirm(List<SettleApplyEntity> rows, SettleApplyEntity anchor,
            String whoParam, String note) {
        String operator = who.checked(whoParam, anchor.getSupplierId());
        if (validator.hasSupplierConfirmation(anchor.getId(), anchor.getVersion())) {
            return queryService.applyRowOf(anchor.getId());
        }
        stepMapper.insert(factory.step(anchor.getId(), anchor.getVersion(), SettleConstants.NODE_SUP, 2,
                operator, note));
        List<Long> ids = rows.stream().map(SettleApplyEntity::getId).toList();
        long confirmed = validator.countSupplierConfirmed(ids, anchor.getVersion());
        if (confirmed == rows.size()) {
            rows.forEach(row -> {
                updateStatus(row.getId(), SettleConstants.APPLY_STATUS_GM, null);
                pricingHistoryHook.recordApplyStatus(row, SettleConstants.APPLY_STATUS_GM, "CONFIRM", "");
            });
            trailWriter.applyBatchStatus(rows, anchor.getVersion(), SettleConstants.APPLY_STATUS_GM, "CONFIRM", "", OaTime.today());
            notifier.gmBatch(rows);
        }
        return queryService.applyRowOf(anchor.getId());
    }

    /** 链上态整批推进 (1/3/4): 资格校验一次, 每行同节点留痕, status+1, 4→5 同落 settled_at */
    private SettleApplyView advance(List<SettleApplyEntity> rows, SettleApplyEntity anchor,
            String[] nodeRole, String whoParam, String note) {
        String operator = Integer.valueOf(SettleConstants.APPLY_STATUS_BIZ).equals(anchor.getStatus())
                ? bizGate.approver(anchor.getProjectId())
                : who.checked(whoParam, anchor.getSupplierId());
        int version = anchor.getVersion();
        for (SettleApplyEntity row : rows) {
            stepMapper.insert(factory.step(row.getId(), version, nodeRole[0], 2, operator, note));
        }
        int next = anchor.getStatus() + 1;
        LocalDateTime settledAt = next == SettleConstants.APPLY_STATUS_SETTLED ? OaTime.now() : null;
        for (SettleApplyEntity row : rows) {
            updateStatus(row.getId(), next, settledAt);
            row.setStatus(next);
            if (settledAt != null) {
                row.setSettledAt(settledAt);
            }
            pricingHistoryHook.recordApplyStatus(row, next,
                    next == SettleConstants.APPLY_STATUS_SETTLED ? "SETTLE" : "APPROVE", note);
        }
        trailWriter.applyBatchStatus(rows, version, next, "PASS", note, OaTime.today());
        notifier.advancedBatch(rows, next);
        if (next == SettleConstants.APPLY_STATUS_SETTLED) {
            recomputeProjects(rows, ProjectAccountingConstants.TRIGGER_SUPPLIER_SETTLED);
        }
        return queryService.applyRowOf(anchor.getId());
    }

    /** 整批涉及项目去重重算 (状态推进到已结算/已结算后驳回) */
    private void recomputeProjects(List<SettleApplyEntity> rows, String trigger) {
        List<Long> projectIds = rows.stream().map(SettleApplyEntity::getProjectId)
                .filter(id -> id != null).distinct().toList();
        for (Long projectId : projectIds) {
            accounting.recompute(projectId, trigger);
        }
    }

    /** 正式提交成功路径先锁项目行并记永久锁定事实 (同事务, 后续任一失败随事务回滚) */
    private void recordSubmitted(List<SettleApplyEntity> rows) {
        rows.stream().map(SettleApplyEntity::getProjectId).filter(id -> id != null).distinct()
                .forEach(projectWindow::recordSupplierSettleSubmitted);
    }

    private static SettleApplyEntity anchorOf(List<SettleApplyEntity> rows, String code) {
        String key = trim(code);
        return rows.stream().filter(r -> key.equals(r.getCode())).findFirst().orElse(rows.get(0));
    }

    private void updateStatus(long id, int status, LocalDateTime settledAt) {
        LambdaUpdateWrapper<SettleApplyEntity> update = new LambdaUpdateWrapper<SettleApplyEntity>()
                .eq(SettleApplyEntity::getId, id)
                .set(SettleApplyEntity::getStatus, status)
                .set(SettleApplyEntity::getUpdatedAt, OaTime.now());
        if (settledAt != null) {
            update.set(SettleApplyEntity::getSettledAt, settledAt);
        }
        applyMapper.update(null, update);
    }

    private void updateReject(long id, int version, String note) {
        applyMapper.update(null, new LambdaUpdateWrapper<SettleApplyEntity>()
                .eq(SettleApplyEntity::getId, id)
                .set(SettleApplyEntity::getStatus, SettleConstants.APPLY_STATUS_RETURNED)
                .set(SettleApplyEntity::getVersion, version)
                .set(SettleApplyEntity::getRemark, note)
                .set(SettleApplyEntity::getRejectNote, note)
                .set(SettleApplyEntity::getUpdatedAt, OaTime.now()));
    }

    private void setAttachFiles(long id, String json) {
        applyMapper.update(null, new LambdaUpdateWrapper<SettleApplyEntity>()
                .eq(SettleApplyEntity::getId, id)
                .set(SettleApplyEntity::getAttachFiles, json));
    }
}
