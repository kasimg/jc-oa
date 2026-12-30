package com.jc.oa.reconcile.factory;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEntity;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEventEntity;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.InvoiceRef;
import com.jc.oa.reconcile.service.ReconcileDiffCalcSupport.Calc;
import com.jc.oa.reconcile.service.ReconcileDiffCalcSupport.Next;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 逐票差异核对实体造行 (factory 层): 新建/重核更新当前状态行, 以及处理历史事件行。
 * 只造行不写库; 写库由对账写服务在同一业务事务内完成。
 */
@Component
public class ReconcileDiffFactory {

    /** 新建核对状态行 */
    public ReconInvoiceDiffEntity create(InvoiceRef inv, Calc calc, Next next) {
        ReconInvoiceDiffEntity row = new ReconInvoiceDiffEntity();
        row.setLockVersion(0);
        apply(row, inv, calc, next);
        return row;
    }

    /** 按最新核对结果覆写当前状态行 (依据变化清当前有效说明/确认, 历史留事件与快照) */
    public void apply(ReconInvoiceDiffEntity row, InvoiceRef inv, Calc calc, Next next) {
        row.setInvoiceId(inv.id());
        row.setInvoiceNo(OaTexts.text(inv.invoiceNo()));
        row.setInvoiceVersion(inv.version() == null ? 1 : inv.version());
        row.setInvoiceAmount(calc.invoiceAmount());
        row.setProjectId(inv.projectId());
        row.setProjectCode(OaTexts.text(inv.projectCode()));
        row.setProjectName(OaTexts.text(inv.projectName()));
        row.setCustomerId(inv.customerId());
        row.setCustomerName(OaTexts.text(inv.customerName()));
        row.setLinkedSettleIds(OaJsonb.write(linkIdsOf(calc)));
        row.setLinkedAmount(calc.linkedAmount());
        row.setDiffAmount(calc.diffAmount());
        row.setDiffSide(calc.diffSide());
        row.setCheckState(next.checkState());
        row.setProgressState(next.progressState());
        row.setBasisVersion(next.basisVersion());
        row.setBasisKey(calc.basisKey());
        if (next.clearExplanation()) {
            row.setExplanation("");
            row.setExplainedBy("");
            row.setExplainedAt(null);
        }
        if (next.clearConfirm()) {
            row.setConfirmedTrailId(null);
            row.setConfirmedBy("");
            row.setConfirmedAt(null);
            row.setConfirmedReason("");
            row.setConfirmedConclusion("");
            row.setConfirmedDiff(null);
        }
    }

    /** 处理历史事件行 (to 状态取行当前状态) */
    public ReconInvoiceDiffEventEntity event(ReconInvoiceDiffEntity row, String eventType,
            String fromCheckState, String fromProgressState, String note, String actorName) {
        ReconInvoiceDiffEventEntity e = new ReconInvoiceDiffEventEntity();
        e.setDiffId(row.getId());
        e.setInvoiceId(row.getInvoiceId());
        e.setEventType(eventType);
        e.setFromCheckState(OaTexts.text(fromCheckState));
        e.setToCheckState(OaTexts.text(row.getCheckState()));
        e.setFromProgressState(OaTexts.text(fromProgressState));
        e.setToProgressState(OaTexts.text(row.getProgressState()));
        e.setDiffAmount(row.getDiffAmount());
        e.setLinkedAmount(row.getLinkedAmount());
        e.setInvoiceAmount(row.getInvoiceAmount());
        e.setBasisVersion(row.getBasisVersion());
        e.setNote(OaTexts.text(note));
        e.setActorName(OaTexts.text(actorName));
        return e;
    }

    private static List<String> linkIdsOf(Calc calc) {
        return com.jc.oa.reconcile.service.ReconcileDiffCalcSupport.linkIds(calc.links());
    }
}
