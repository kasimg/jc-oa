package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.service.ProjectAccountingWriteService;
import com.jc.oa.ar.service.ArInvoiceLinkWriteService;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.reconcile.service.ReconcileDiffRecheckWriteService;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleCustomerMoveRequest;
import com.jc.oa.settle.dto.SettleCustomerView;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.mapper.SettleCustomerMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户结算独立「调整归属月」写服务 (POST /api/settle/customer-move-month, ticket 07):
 * 业务闸 requireBizViewer → 原记录归属/版本校验 → 目标月占用咨询锁校验 (STL-0063) →
 * 只改归属月并 CAS 递增版本, 保留原实际期间/明细/结算说明/创建人与创建时间及发票关联 →
 * 写时间线 CORRECT (归属月前后值+原因) → 发票关联额同步/差异重核 → 经营核算重算。
 */
@Transactional
@Service
@RequiredArgsConstructor
public class SettleCustomerMonthMoveWriteService {

    private final SettleCustomerMapper customerMapper;
    private final SettleCustomerValidator validator;
    private final SettleCustomerPeriodValidator periodValidator;
    private final SettleBizApproveGate bizGate;
    private final SettleCustomerQueryService queryService;
    private final SettleCustomerLineWriter lineWriter;
    private final SettleCustomerTrailWriter trailWriter;
    private final ReconcileDiffRecheckWriteService reconcileSync;
    private final ArInvoiceLinkWriteService arLinkWrite;
    private final ProjectAccountingWriteService accounting;
    private final SettlePricingHistoryHook pricingHistoryHook;

    /** 调整归属月: 目标月已有任一有效记录拒绝 (STL-0063) 并引导手动更正, 原记录不变 */
    public SettleCustomerView move(SettleCustomerMoveRequest req) {
        SettleProjectRefMapper.CustomerProjRef project = requireAuthorizedProject(req);
        SettleCustomerEntity existing = periodValidator.requireExistingRecord(req.recordId(),
                project.pid());
        periodValidator.requireVersion(req.version(), existing);
        String targetMonth = requireTargetMonth(req);
        periodValidator.requireCorrectionReason(true, req.reason());
        String oldMonth = existing.getPeriod();
        if (targetMonth.equals(oldMonth)) {
            return queryService.loadView(project, targetMonth);
        }
        periodValidator.lockAndRequireMonthFree(project.pid(), targetMonth, existing.getId());
        moveHeader(existing, targetMonth);
        recordMove(project, existing, oldMonth, targetMonth, req.reason());
        syncLinked(existing);
        accounting.recompute(project.pid(), ProjectAccountingConstants.TRIGGER_CUSTOMER_SETTLE);
        return queryService.loadView(project, targetMonth);
    }

    private SettleProjectRefMapper.CustomerProjRef requireAuthorizedProject(
            SettleCustomerMoveRequest req) {
        SettleProjectRefMapper.CustomerProjRef project = validator.requireProject(req.project());
        validator.requireCustomerNotDeleting(project.customerId());
        validator.requireProjectNotDeleting(project.pid());
        bizGate.requireBizViewer(project.pid());
        return project;
    }

    private String requireTargetMonth(SettleCustomerMoveRequest req) {
        String month = validator.requireMonth(
                OaTexts.firstNonBlank(req.attributionMonth(), req.month()));
        validator.requireNotFuture(month);
        return month;
    }

    /** 只改归属月并 CAS 递增版本; 原实际期间/明细/说明/创建人/创建时间/发票关系保持不动 */
    private void moveHeader(SettleCustomerEntity existing, String targetMonth) {
        existing.setPeriod(targetMonth);
        existing.setLegacyDupExempt(false);
        int currentVersion = existing.getVersion() == null ? 1 : existing.getVersion();
        existing.setVersion(currentVersion + 1);
        int[] updated = new int[1];
        DupKeyGuard.guard(() -> updated[0] = customerMapper.update(existing,
                Wrappers.<SettleCustomerEntity>lambdaUpdate()
                        .eq(SettleCustomerEntity::getId, existing.getId())
                        .eq(SettleCustomerEntity::getVersion, currentVersion)),
                SettleErrorCode.DUP_UKS);
        periodValidator.requireVersionUpdated(updated[0]);
    }

    /** 留痕: 归属月前后值 + 原因 + 操作人/时间; 历史计价台账按新归属月追加版本 */
    private void recordMove(SettleProjectRefMapper.CustomerProjRef project,
            SettleCustomerEntity saved, String oldMonth, String newMonth, String reason) {
        String projectName = OaTexts.firstNonBlank(saved.getSnapshotProjectName(), project.pname());
        trailWriter.record(saved.getId(), saved.getVersion(), project.pcode(), projectName,
                saved.getEndOn(), "CORRECT", OaTexts.trim(reason),
                List.of(TrailFieldChangeInput.of("attribution_month", "归属月", oldMonth, newMonth)));
        pricingHistoryHook.recordCustomerSaved(saved, lineWriter.linesOf(saved.getId()), true,
                OaTexts.trim(reason));
    }

    /** 发票关联额同步 (金额不变) + 依据版本变化重检差异 (原确认不沿用) */
    private void syncLinked(SettleCustomerEntity saved) {
        arLinkWrite.syncSettleAmount(saved.getId(), saved.getAmountTotal());
        reconcileSync.recheckForSettle(saved.getId());
    }
}
