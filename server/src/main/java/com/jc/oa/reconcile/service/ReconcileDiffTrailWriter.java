package com.jc.oa.reconcile.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailDocumentInput;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.dto.TrailSnapshotInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.service.BizTrailWriteService;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEntity;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.InvoiceRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.LinkSettleRef;
import com.jc.oa.reconcile.service.ReconcileDiffCalcSupport.Calc;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 逐票差异核对统一业务留痕写出 (ticket 07): 重核状态流转、差异说明、财务确认状态与
 * 不可篡改确认快照 (CONFIRM_SNAPSHOT: 原单据及版本/关联关系/计算依据与规则版本/金额/差额/
 * 确认人/时间/原因/结论) 均与业务数据同事务提交, 历史只追加。
 */
@Component
@RequiredArgsConstructor
public class ReconcileDiffTrailWriter {

    private final BizTrailWriteService trailWrite;

    /** 重核/创建状态流转 (fromStatus 为空 = 首次创建) */
    public void recordRecheck(ReconInvoiceDiffEntity row, String action, String fromStatus,
            String reason) {
        String toStatus = ReconcileDiffCalcSupport.pair(row.getCheckState(), row.getProgressState());
        trailWrite.recordStatusChange(new TrailStatusInput(doc(row), OaTime.today(), action,
                TrailActorInput.currentUser(), OaTexts.trim(reason), OaTexts.text(fromStatus), toStatus));
    }

    /** 补充差异说明: 进度首次转处理中记状态流转; 处理中再补记说明字段变更 (无敏感字段免原因) */
    public void recordExplain(ReconInvoiceDiffEntity row, String oldProgress, String oldExplanation,
            String note) {
        if (!ReconcileConstants.PROGRESS_IN_PROGRESS.equals(oldProgress)) {
            String from = ReconcileDiffCalcSupport.pair(row.getCheckState(), oldProgress);
            String to = ReconcileDiffCalcSupport.pair(row.getCheckState(), row.getProgressState());
            trailWrite.recordStatusChange(new TrailStatusInput(doc(row), OaTime.today(), "EXPLAIN",
                    TrailActorInput.currentUser(), OaTexts.trim(note), from, to));
            return;
        }
        trailWrite.recordFieldChange(new TrailChangesInput(doc(row), OaTime.today(), "EXPLAIN",
                TrailActorInput.currentUser(), "",
                List.of(TrailFieldChangeInput.of("explanation", "差异说明",
                        OaTexts.text(oldExplanation), OaTexts.text(row.getExplanation())))));
    }

    /** 财务确认: 待确认 → 已确认/已确认 状态流转 */
    public void recordConfirmStatus(ReconInvoiceDiffEntity row, String oldCheck, String oldProgress,
            String reason) {
        String from = ReconcileDiffCalcSupport.pair(oldCheck, oldProgress);
        String to = ReconcileDiffCalcSupport.pair(row.getCheckState(), row.getProgressState());
        trailWrite.recordStatusChange(new TrailStatusInput(doc(row), OaTime.today(), "CONFIRM",
                TrailActorInput.currentUser(), OaTexts.trim(reason), from, to));
    }

    /** 写入不可篡改对账确认快照, 返回 biz_trail_record id (挂到当前有效确认) */
    public Long recordConfirmSnapshot(ReconInvoiceDiffEntity row, InvoiceRef inv, Calc calc,
            String reason, String conclusion, String confirmedBy, LocalDateTime confirmedAt) {
        TrailSnapshotInput.Snapshot snapshot = new TrailSnapshotInput.Snapshot(
                documentsOf(inv, calc.links()), relationsOf(calc.links()), basisOf(inv, calc),
                ReconcileConstants.RULE_VERSION, amountsOf(calc),
                OaMoneyUtils.moneyText(calc.diffAmount()), conclusion, confirmedBy,
                OaTime.DATE_TIME.format(confirmedAt));
        return trailWrite.recordConfirmSnapshot(new TrailSnapshotInput(doc(row), OaTime.today(),
                "CONFIRM", TrailActorInput.currentUser(), OaTexts.trim(reason), snapshot));
    }

    private static List<TrailSnapshotInput.DocRef> documentsOf(InvoiceRef inv, List<LinkSettleRef> links) {
        List<TrailSnapshotInput.DocRef> out = new ArrayList<>();
        out.add(new TrailSnapshotInput.DocRef(TrailDocTypeEnum.SALES_INVOICE.code(), inv.id(),
                OaTexts.text(inv.invoiceNo()), inv.version() == null ? 1 : inv.version()));
        for (LinkSettleRef link : links) {
            out.add(new TrailSnapshotInput.DocRef(TrailDocTypeEnum.CUSTOMER_SETTLEMENT.code(),
                    link.settleId(), "CS-" + link.settleId(),
                    link.settleVersion() == null ? 1 : link.settleVersion()));
        }
        return out;
    }

    private static List<Map<String, Object>> relationsOf(List<LinkSettleRef> links) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (LinkSettleRef link : links) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("settleId", String.valueOf(link.settleId()));
            item.put("attributionMonth", OaTexts.text(link.period()));
            item.put("startOn", link.startOn() == null ? "" : link.startOn().toString());
            item.put("endOn", link.endOn() == null ? "" : link.endOn().toString());
            item.put("linkAmount", OaMoneyUtils.moneyText(link.linkAmount()));
            item.put("settleAmount", OaMoneyUtils.moneyText(link.settleAmount()));
            item.put("settleVersion", link.settleVersion() == null ? 1 : link.settleVersion());
            out.add(item);
        }
        return out;
    }

    private static Map<String, Object> basisOf(InvoiceRef inv, Calc calc) {
        Map<String, Object> basis = new LinkedHashMap<>();
        basis.put("formula", ReconcileConstants.FORMULA);
        basis.put("compareRule", ReconcileConstants.COMPARE_RULE);
        basis.put("invoiceId", String.valueOf(inv.id()));
        basis.put("invoiceVersion", inv.version() == null ? 1 : inv.version());
        basis.put("invoiceAmount", OaMoneyUtils.moneyText(calc.invoiceAmount()));
        basis.put("linkedAmount", OaMoneyUtils.moneyText(calc.linkedAmount()));
        basis.put("linkedSettleCount", calc.links().size());
        basis.put("links", relationsOf(calc.links()));
        basis.put("moneyRuleVersion", OaMoneyUtils.RULE_VERSION);
        basis.put("calcRuleVersion", ReconcileConstants.RULE_VERSION);
        return basis;
    }

    private static List<TrailSnapshotInput.Amount> amountsOf(Calc calc) {
        return List.of(
                new TrailSnapshotInput.Amount("发票价税合计", ReconcileConstants.FIELD_INVOICE_AMOUNT,
                        OaMoneyUtils.moneyText(calc.invoiceAmount())),
                new TrailSnapshotInput.Amount("关联客户结算含税合计", ReconcileConstants.FIELD_LINKED_AMOUNT,
                        OaMoneyUtils.moneyText(calc.linkedAmount())),
                new TrailSnapshotInput.Amount("结算开票差额", ReconcileConstants.FIELD_DIFF_AMOUNT,
                        OaMoneyUtils.moneyText(calc.diffAmount())));
    }

    private static TrailDocumentInput doc(ReconInvoiceDiffEntity row) {
        return new TrailDocumentInput(TrailDocTypeEnum.RECONCILE_DIFF.code(), row.getId(), row.getInvoiceNo(),
                row.getBasisVersion(), OaTexts.text(row.getProjectCode()),
                OaTexts.text(row.getProjectName()), "", "");
    }
}
