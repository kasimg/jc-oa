package com.jc.oa.reconcile.mapping;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.trail.dto.TimelineRowView;
import com.jc.oa.common.trail.dto.TimelineRowView.SnapshotView;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.dto.ReconDiffEventView;
import com.jc.oa.reconcile.dto.ReconInvoiceDiffView;
import com.jc.oa.reconcile.dto.ReconSnapshotView;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEntity;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEventEntity;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.InvoiceRef;
import com.jc.oa.reconcile.service.ReconcileDiffCalcSupport;
import com.jc.oa.reconcile.service.ReconcileDiffCalcSupport.Calc;
import com.jc.oa.reconcile.service.ReconcileDiffCalcSupport.Next;
import java.math.BigDecimal;
import java.util.List;

/**
 * 逐票差异核对实体 → 视图纯映射 (mapping 层 final static): 已入册行按库内状态输出,
 * 未入册销项发票按实时计算派生 (不写库); 金额统一两位小数十进制字符串。
 */
public final class ReconcileDiffMapping {

    private ReconcileDiffMapping() {
    }

    public static ReconInvoiceDiffView view(InvoiceRef inv, Calc calc, ReconInvoiceDiffEntity stored,
            List<ReconDiffEventView> events, List<ReconSnapshotView> snapshots) {
        State state = statedOf(calc, stored);
        return new ReconInvoiceDiffView(
                stored == null || stored.getId() == null ? "" : String.valueOf(stored.getId()),
                String.valueOf(inv.id()), OaTexts.text(inv.invoiceNo()),
                inv.version() == null ? 1 : inv.version(),
                inv.issuedOn() == null ? "" : inv.issuedOn().toString(),
                OaTexts.text(inv.projectCode()), OaTexts.text(inv.projectName()),
                inv.customerId() == null ? "" : String.valueOf(inv.customerId()),
                OaTexts.text(inv.customerName()), OaTexts.text(inv.customerShort()),
                state.invoiceAmount(), state.linkedAmount(), state.diffAmount(), state.diffSide(),
                state.checkStatus(), state.progressStatus(), state.basisVersion(),
                state.linkedSettleIds(), state.explanation(), state.explainedBy(), state.explainedAt(),
                state.confirmedBy(), state.confirmedAt(), state.confirmedReason(),
                state.confirmedConclusion(), state.confirmedDiff(),
                snapshots == null ? List.of() : snapshots,
                events == null ? List.of() : events);
    }

    /** 结转账内当前状态 (已入册行) 或实时派生 (未入册: 一致不建差异事项/待确认待处理/待关联待办) */
    private static State statedOf(Calc calc, ReconInvoiceDiffEntity stored) {
        if (stored != null) {
            return storedState(stored);
        }
        Next derived = ReconcileDiffCalcSupport.next(null, calc);
        return new State(
                OaMoneyUtils.moneyText(calc.invoiceAmount()),
                OaMoneyUtils.moneyText(calc.linkedAmount()),
                calc.diffAmount() == null ? "" : OaMoneyUtils.moneyText(calc.diffAmount()),
                OaTexts.text(calc.diffSide()), derived.checkState(), derived.progressState(),
                derived.basisVersion(), ReconcileDiffCalcSupport.linkIds(calc.links()),
                "", "", "", "", "", "", "", "");
    }

    private static State storedState(ReconInvoiceDiffEntity s) {
        return new State(
                OaMoneyUtils.moneyText(s.getInvoiceAmount()),
                OaMoneyUtils.moneyText(s.getLinkedAmount()),
                s.getDiffAmount() == null ? "" : OaMoneyUtils.moneyText(s.getDiffAmount()),
                OaTexts.text(s.getDiffSide()), OaTexts.text(s.getCheckState()),
                OaTexts.text(s.getProgressState()),
                s.getBasisVersion() == null ? 1 : s.getBasisVersion(),
                linkIdsOf(s), OaTexts.text(s.getExplanation()), OaTexts.text(s.getExplainedBy()),
                dateTime(s.getExplainedAt()), OaTexts.text(s.getConfirmedBy()),
                dateTime(s.getConfirmedAt()), OaTexts.text(s.getConfirmedReason()),
                OaTexts.text(s.getConfirmedConclusion()),
                s.getConfirmedDiff() == null ? "" : OaMoneyUtils.moneyText(s.getConfirmedDiff()));
    }

    private static List<String> linkIdsOf(ReconInvoiceDiffEntity s) {
        return OaJsonb.readStrList(OaTexts.text(s.getLinkedSettleIds()));
    }

    public static ReconDiffEventView event(ReconInvoiceDiffEventEntity e) {
        return new ReconDiffEventView(
                e.getId() == null ? "" : String.valueOf(e.getId()), OaTexts.text(e.getEventType()),
                ReconcileConstants.eventText(e.getEventType()), OaTexts.text(e.getFromCheckState()),
                OaTexts.text(e.getToCheckState()), OaTexts.text(e.getFromProgressState()),
                OaTexts.text(e.getToProgressState()),
                e.getBasisVersion() == null ? 1 : e.getBasisVersion(), OaTexts.text(e.getNote()),
                OaTexts.text(e.getActorName()), dateTime(e.getCreatedAt()));
    }

    /** 时间线 CONFIRM_SNAPSHOT 行 → 确认快照视图 (无快照桶返回 null) */
    public static ReconSnapshotView snapshot(TimelineRowView row) {
        SnapshotView snap = row.snapshot();
        if (snap == null) {
            return null;
        }
        return new ReconSnapshotView(row.id(), row.occurredOn(), row.operatedAt(), snap.confirmedBy(),
                snap.confirmedAt(), row.reason(), snap.conclusion(), snap.diff(), snap.ruleVersion(),
                snap.documents() == null ? List.of() : snap.documents(), snap.relations(), snap.basis(),
                snap.amounts() == null ? List.of() : snap.amounts());
    }

    private static String dateTime(java.time.LocalDateTime value) {
        return value == null ? "" : OaTime.DATE_TIME.format(value);
    }

    /** 行当前状态内部聚合 */
    private record State(String invoiceAmount, String linkedAmount, String diffAmount, String diffSide,
            String checkStatus, String progressStatus, int basisVersion, List<String> linkedSettleIds,
            String explanation, String explainedBy, String explainedAt, String confirmedBy,
            String confirmedAt, String confirmedReason, String confirmedConclusion, String confirmedDiff) {
    }

    /** 快照差额文本 (调用方多使用金额文本场景; 统一走 OaMoneyUtils) */
    public static String money(BigDecimal value) {
        return OaMoneyUtils.moneyText(value);
    }
}
