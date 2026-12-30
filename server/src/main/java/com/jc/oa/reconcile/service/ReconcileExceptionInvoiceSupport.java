package com.jc.oa.reconcile.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.ReconcileExceptionConstants;
import com.jc.oa.reconcile.dto.ReconInvoiceDiffView;
import com.jc.oa.reconcile.dto.ReconcileExceptionView;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.CustomerSettleRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.InvoiceRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.ReceivableRef;
import com.jc.oa.reconcile.mapping.ReconcileExceptionMapping;
import com.jc.oa.reconcile.mapping.ReconcileExceptionMapping.Builder;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 客户侧异常/待办行构造 (ticket 10): 先开票待关联结算、逐票结算开票差异、客户已结算未开票、
 * 已开票未回款 (账期内待办/超过约定回款日逾期异常); 行带核对状态与处理进度及历史事件/快照。
 */
final class ReconcileExceptionInvoiceSupport {

    private ReconcileExceptionInvoiceSupport() {
    }

    static List<ReconcileExceptionView> pendingLinks(List<ReconInvoiceDiffView> diffs) {
        List<ReconcileExceptionView> out = new ArrayList<>();
        for (ReconInvoiceDiffView row : diffs) {
            if (!ReconcileConstants.CHECK_PENDING_LINK.equals(OaTexts.text(row.checkStatus()))) {
                continue;
            }
            Builder b = ReconcileExceptionMapping.builder();
            b.category = ReconcileExceptionConstants.CAT_INVOICE_PENDING_LINK;
            b.kind = ReconcileExceptionConstants.KIND_TODO;
            b.progressStatus = ReconcileConstants.PROGRESS_TODO;
            b.open = true;
            fillDiff(b, row);
            out.add(b.build());
        }
        return out;
    }

    static List<ReconcileExceptionView> diffs(List<ReconInvoiceDiffView> diffs) {
        List<ReconcileExceptionView> out = new ArrayList<>();
        for (ReconInvoiceDiffView row : diffs) {
            if (!ReconcileExceptionSupport.diffException(row)) {
                continue;
            }
            Builder b = ReconcileExceptionMapping.builder();
            b.category = ReconcileExceptionConstants.CAT_INVOICE_DIFF;
            b.kind = ReconcileExceptionConstants.KIND_EXCEPTION;
            b.open = ReconcileExceptionSupport.diffOpen(row);
            fillDiff(b, row);
            b.confirmedDiff = OaTexts.text(row.confirmedDiff());
            b.confirmedBy = OaTexts.text(row.confirmedBy());
            b.confirmedAt = OaTexts.text(row.confirmedAt());
            b.confirmedReason = OaTexts.text(row.confirmedReason());
            b.confirmedConclusion = OaTexts.text(row.confirmedConclusion());
            out.add(b.build());
        }
        return out;
    }

    private static void fillDiff(Builder b, ReconInvoiceDiffView row) {
        String proj = OaTexts.text(row.proj());
        b.key = ReconcileExceptionSupport.key(b.category, OaTexts.text(row.invoiceId()));
        b.categoryText = ReconcileExceptionConstants.categoryText(b.category);
        b.kindText = ReconcileExceptionConstants.kindText(b.kind);
        b.proj = proj;
        b.projectName = OaTexts.text(row.projectName());
        b.projectCodes = proj.isEmpty() ? List.of() : List.of(proj);
        b.customerName = OaTexts.text(row.customerName());
        b.customerShort = OaTexts.text(row.customerShort());
        b.refType = ReconcileExceptionConstants.REF_INVOICE;
        b.refId = OaTexts.text(row.invoiceId());
        b.docNo = OaTexts.text(row.invoiceNo());
        b.month = ReconcileExceptionSupport.monthOfDateText(row.issuedOn());
        b.checkStatus = OaTexts.text(row.checkStatus());
        b.progressStatus = OaTexts.text(row.progressStatus());
        b.basisVersion = row.basisVersion();
        b.invoiceAmount = OaTexts.text(row.invoiceAmount());
        b.linkedAmount = OaTexts.text(row.linkedAmount());
        b.diffAmount = OaTexts.text(row.diffAmount());
        b.diffSide = OaTexts.text(row.diffSide());
        b.explanation = OaTexts.text(row.explanation());
        b.explainedBy = OaTexts.text(row.explainedBy());
        b.explainedAt = OaTexts.text(row.explainedAt());
        b.events = row.events() == null ? List.of() : row.events();
        b.snapshots = row.snapshots() == null ? List.of() : row.snapshots();
    }

    /** 已回款发票更正金额后的回款金额差异: 到账金额 (已回款应收金额) − 当前发票价税合计, 精确到分非零 */
    static List<ReconcileExceptionView> receiptDiffs(ReconcileExceptionSource.Snapshot snap) {
        Map<Long, ReceivableRef> receivableByInvoice = new LinkedHashMap<>();
        for (ReceivableRef r : snap.receivables()) {
            if (r.invoiceId() != null) {
                receivableByInvoice.putIfAbsent(r.invoiceId(), r);
            }
        }
        List<ReconcileExceptionView> out = new ArrayList<>();
        for (InvoiceRef inv : snap.invoices()) {
            ReceivableRef ar = receivableByInvoice.get(inv.id());
            if (ar == null || !ReconcileExceptionSupport.paidReceivable(ar.status())) {
                continue;
            }
            BigDecimal diff = OaMoneyUtils.cents(ar.amount())
                    .subtract(OaMoneyUtils.cents(inv.amountIncl()));
            if (diff.signum() != 0) {
                out.add(receiptDiff(inv, ar, diff));
            }
        }
        return out;
    }

    private static ReconcileExceptionView receiptDiff(InvoiceRef inv, ReceivableRef ar,
            BigDecimal diff) {
        Builder b = ReconcileExceptionMapping.builder();
        b.category = ReconcileExceptionConstants.CAT_RECEIPT_DIFF;
        b.kind = ReconcileExceptionConstants.KIND_EXCEPTION;
        b.categoryText = ReconcileExceptionConstants.categoryText(b.category);
        b.kindText = ReconcileExceptionConstants.kindText(b.kind);
        b.open = true;
        b.key = ReconcileExceptionSupport.key(b.category, String.valueOf(inv.id()));
        b.proj = OaTexts.text(inv.projectCode());
        b.projectName = OaTexts.text(inv.projectName());
        b.projectCodes = b.proj.isEmpty() ? List.of() : List.of(b.proj);
        b.customerName = OaTexts.text(inv.customerName());
        b.customerShort = OaTexts.text(inv.customerShort());
        b.refType = ReconcileExceptionConstants.REF_INVOICE;
        b.refId = String.valueOf(inv.id());
        b.docNo = OaTexts.text(inv.invoiceNo());
        b.month = ReconcileExceptionSupport.monthOf(inv.issuedOn());
        b.invoiceAmount = ReconcileExceptionSupport.money(inv.amountIncl());
        b.receivableAmount = ReconcileExceptionSupport.money(ar.amount());
        b.diffAmount = ReconcileExceptionSupport.money(diff);
        return b.build();
    }

    static List<ReconcileExceptionView> uninvoiced(ReconcileExceptionSource.Snapshot snap) {
        Set<Long> linked = snap.linkedSettleIds();
        List<ReconcileExceptionView> out = new ArrayList<>();
        for (CustomerSettleRef period : snap.periods()) {
            if (linked.contains(period.id())
                    || !ReconcileExceptionSupport.amountPositive(period.amountTotal())
                    || OaTexts.text(period.projectCode()).isEmpty()) {
                continue;
            }
            Builder b = ReconcileExceptionMapping.builder();
            b.category = ReconcileExceptionConstants.CAT_SETTLE_UNINVOICED;
            b.kind = ReconcileExceptionConstants.KIND_TODO;
            b.categoryText = ReconcileExceptionConstants.categoryText(b.category);
            b.kindText = ReconcileExceptionConstants.kindText(b.kind);
            b.key = ReconcileExceptionSupport.key(b.category, String.valueOf(period.id()));
            b.refType = ReconcileExceptionConstants.REF_SETTLE;
            b.refId = String.valueOf(period.id());
            b.docNo = "CS-" + period.id();
            b.month = OaTexts.text(period.period());
            b.period = OaTexts.text(period.period());
            b.settleAmount = ReconcileExceptionSupport.money(period.amountTotal());
            b.proj = OaTexts.text(period.projectCode());
            b.projectName = OaTexts.text(period.projectName());
            b.projectCodes = List.of(b.proj);
            b.customerName = OaTexts.text(period.customerName());
            b.customerShort = OaTexts.text(period.customerShort());
            b.open = true;
            out.add(b.build());
        }
        return out;
    }

    static List<ReconcileExceptionView> unpaid(ReconcileExceptionSource.Snapshot snap,
            LocalDate asOf) {
        Map<Long, InvoiceRef> invoiceById = new LinkedHashMap<>();
        for (InvoiceRef inv : snap.invoices()) {
            invoiceById.put(inv.id(), inv);
        }
        Set<Long> invoicedIds = new LinkedHashSet<>();
        for (ReceivableRef r : snap.receivables()) {
            if (r.invoiceId() != null) {
                invoicedIds.add(r.invoiceId());
            }
        }
        List<ReconcileExceptionView> out = new ArrayList<>();
        addUnpaidReceivables(out, snap, invoiceById, asOf);
        addUnpaidInvoices(out, snap, invoicedIds, asOf);
        return out;
    }

    private static void addUnpaidReceivables(List<ReconcileExceptionView> out,
            ReconcileExceptionSource.Snapshot snap, Map<Long, InvoiceRef> invoiceById,
            LocalDate asOf) {
        for (ReceivableRef r : snap.receivables()) {
            if (ReconcileExceptionSupport.paidReceivable(r.status())
                    || (r.invoiceId() == null && OaTexts.text(r.invoiceNo()).isEmpty())) {
                continue;
            }
            InvoiceRef inv = r.invoiceId() == null ? null : invoiceById.get(r.invoiceId());
            out.add(unpaidReceivable(r, inv, asOf));
        }
    }

    private static void addUnpaidInvoices(List<ReconcileExceptionView> out,
            ReconcileExceptionSource.Snapshot snap, Set<Long> invoicedIds, LocalDate asOf) {
        for (InvoiceRef inv : snap.invoices()) {
            if (Integer.valueOf(0).equals(inv.payState()) && !invoicedIds.contains(inv.id())) {
                out.add(unpaidInvoice(inv, asOf));
            }
        }
    }

    private static ReconcileExceptionView unpaidReceivable(ReceivableRef r, InvoiceRef inv,
            LocalDate asOf) {
        LocalDate due = ReconcileExceptionSupport.effectiveDue(r.dueOn());
        Builder b = unpaidBase(due, asOf);
        b.refType = ReconcileExceptionConstants.REF_RECEIVABLE;
        b.refId = String.valueOf(r.id());
        b.docNo = !OaTexts.text(r.invoiceNo()).isEmpty() ? OaTexts.text(r.invoiceNo())
                : OaTexts.text(r.code());
        b.month = inv == null ? "" : ReconcileExceptionSupport.monthOf(inv.issuedOn());
        b.receivableAmount = ReconcileExceptionSupport.money(r.amount());
        b.proj = OaTexts.text(r.projectCode());
        b.projectName = OaTexts.text(r.projectName());
        b.projectCodes = b.proj.isEmpty() ? List.of() : List.of(b.proj);
        b.customerName = OaTexts.text(r.customerName());
        b.customerShort = OaTexts.text(r.customerShort());
        b.dueDate = ReconcileExceptionSupport.date(due);
        b.overdueDays = ReconcileExceptionSupport.overdueDays(due, asOf);
        b.key = ReconcileExceptionSupport.key(b.category, String.valueOf(r.id()));
        return b.build();
    }

    private static ReconcileExceptionView unpaidInvoice(InvoiceRef inv, LocalDate asOf) {
        LocalDate due = ReconcileExceptionSupport.effectiveDue(null);
        Builder b = unpaidBase(due, asOf);
        b.refType = ReconcileExceptionConstants.REF_INVOICE;
        b.refId = String.valueOf(inv.id());
        b.docNo = OaTexts.text(inv.invoiceNo());
        b.month = ReconcileExceptionSupport.monthOf(inv.issuedOn());
        b.receivableAmount = ReconcileExceptionSupport.money(inv.amountIncl());
        b.proj = OaTexts.text(inv.projectCode());
        b.projectName = OaTexts.text(inv.projectName());
        b.projectCodes = b.proj.isEmpty() ? List.of() : List.of(b.proj);
        b.customerName = OaTexts.text(inv.customerName());
        b.customerShort = OaTexts.text(inv.customerShort());
        b.dueDate = ReconcileExceptionSupport.date(due);
        b.overdueDays = ReconcileExceptionSupport.overdueDays(due, asOf);
        b.key = ReconcileExceptionSupport.key(b.category, String.valueOf(inv.id()));
        return b.build();
    }

    private static Builder unpaidBase(LocalDate due, LocalDate asOf) {
        boolean overdue = ReconcileExceptionSupport.overdue(due, asOf);
        Builder b = ReconcileExceptionMapping.builder();
        b.category = overdue ? ReconcileExceptionConstants.CAT_INVOICE_OVERDUE
                : ReconcileExceptionConstants.CAT_INVOICE_UNPAID;
        b.kind = overdue ? ReconcileExceptionConstants.KIND_EXCEPTION
                : ReconcileExceptionConstants.KIND_TODO;
        b.categoryText = ReconcileExceptionConstants.categoryText(b.category);
        b.kindText = ReconcileExceptionConstants.kindText(b.kind);
        b.open = true;
        return b;
    }
}
