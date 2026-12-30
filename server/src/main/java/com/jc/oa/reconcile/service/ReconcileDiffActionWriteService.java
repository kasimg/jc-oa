package com.jc.oa.reconcile.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.dto.ReconConfirmRequest;
import com.jc.oa.reconcile.dto.ReconExplainRequest;
import com.jc.oa.reconcile.dto.ReconInvoiceDiffView;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEntity;
import com.jc.oa.reconcile.factory.ReconcileDiffFactory;
import com.jc.oa.reconcile.mapper.ReconInvoiceDiffEventMapper;
import com.jc.oa.reconcile.mapper.ReconInvoiceDiffMapper;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.InvoiceRef;
import com.jc.oa.reconcile.service.ReconcileDiffCalcSupport.Calc;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 逐票差异说明与财务确认写服务 (ticket 07):
 *   说明: 商务或财务补充差异说明 → 待确认/处理中 (依据已变先提示重新核对);
 *   确认: 财务按权限校验依据版本 (过期拦截提示查看最新内容重新核对, 不改数据不落确认),
 *         通过后写不可篡改确认快照并转已确认/已确认; 确认不改账、不核销欠款、不增加审批链。
 */
@Service
@RequiredArgsConstructor
public class ReconcileDiffActionWriteService {

    private final ReconcileRefMapper refMapper;
    private final ReconInvoiceDiffMapper diffMapper;
    private final ReconInvoiceDiffEventMapper eventMapper;
    private final ReconcileDiffValidator validator;
    private final ReconcileDiffFactory factory;
    private final ReconcileDiffTrailWriter trailWriter;
    private final ReconcileDiffQueryService queryService;
    private final RoleViewSource roles;

    /** /api/reconcile/diff-explain */
    @Transactional
    public ReconInvoiceDiffView explain(ReconExplainRequest req) {
        InvoiceRef inv = validator.requireSalesInvoice(req.invoiceId());
        validator.requireVisibleProject(inv.projectCode());
        Calc calc = calcOf(inv);
        ReconInvoiceDiffEntity diff = validator.requireDiff(inv.id());
        String note = validator.requireNote(req.note());
        validator.requireExplainable(diff, calc);
        String oldProgress = diff.getProgressState();
        String oldExplanation = diff.getExplanation();
        String actor = ActorUtils.nicknameOrSystem();
        diff.setProgressState(ReconcileConstants.PROGRESS_IN_PROGRESS);
        diff.setExplanation(note);
        diff.setExplainedBy(actor);
        diff.setExplainedAt(OaTime.now());
        casUpdate(diff);
        eventMapper.insert(factory.event(diff, ReconcileConstants.EVENT_EXPLAIN, diff.getCheckState(),
                oldProgress, note, actor));
        trailWriter.recordExplain(diff, oldProgress, oldExplanation, note);
        return queryService.rowOf(inv.id(), roles.current());
    }

    /** /api/reconcile/diff-confirm */
    @Transactional
    public ReconInvoiceDiffView confirm(ReconConfirmRequest req) {
        validator.requireFinanceConfirm();
        InvoiceRef inv = validator.requireSalesInvoice(req.invoiceId());
        Calc calc = calcOf(inv);
        ReconInvoiceDiffEntity diff = validator.requireDiff(inv.id());
        validator.requireConfirmable(diff, calc, req.basisVersion(), req.reason());
        String reason = OaTexts.trim(req.reason());
        String conclusion = validator.conclusionOf(req.conclusion(), ReconcileConstants.DEFAULT_CONCLUSION);
        String oldCheck = diff.getCheckState();
        String oldProgress = diff.getProgressState();
        String actor = ActorUtils.nicknameOrSystem();
        LocalDateTime now = OaTime.now();
        Long trailId = trailWriter.recordConfirmSnapshot(diff, inv, calc, reason, conclusion, actor, now);
        diff.setCheckState(ReconcileConstants.CHECK_CONFIRMED);
        diff.setProgressState(ReconcileConstants.PROGRESS_CONFIRMED);
        diff.setConfirmedTrailId(trailId);
        diff.setConfirmedBy(actor);
        diff.setConfirmedAt(now);
        diff.setConfirmedReason(reason);
        diff.setConfirmedConclusion(conclusion);
        diff.setConfirmedDiff(calc.diffAmount());
        casUpdate(diff);
        eventMapper.insert(factory.event(diff, ReconcileConstants.EVENT_CONFIRM, oldCheck, oldProgress,
                reason, actor));
        trailWriter.recordConfirmStatus(diff, oldCheck, oldProgress, reason);
        return queryService.rowOf(inv.id(), roles.current());
    }

    private void casUpdate(ReconInvoiceDiffEntity diff) {
        int expected = diff.getLockVersion() == null ? 0 : diff.getLockVersion();
        diff.setLockVersion(expected + 1);
        int updated = diffMapper.update(diff, Wrappers.<ReconInvoiceDiffEntity>lambdaUpdate()
                .eq(ReconInvoiceDiffEntity::getId, diff.getId())
                .eq(ReconInvoiceDiffEntity::getLockVersion, expected));
        validator.requireCasUpdated(updated);
    }

    private Calc calcOf(InvoiceRef inv) {
        return ReconcileDiffCalcSupport.calc(inv, refMapper.linksByInvoice(inv.id()));
    }
}
