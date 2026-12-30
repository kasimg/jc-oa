package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.mapper.SettleInternalCostRefMapper.InternalSettleRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.InvoiceRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目月度对账台账读服务 (GET /api/reconcileLedger): 各业务域按本域统计月份归集后按项目×自然月
 * 合并一行, 客户金额项目级只计一次; 发生额按期间归集, 未付清余额取当月末; 其他应付 = 已终审
 * 项目报销按费用归属月计; scope=mine 经 ReadGate 按 proj 并集裁行, 供应商整键不发。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleReconcileLedgerQueryService {

    private final SettleReconcileSource source;
    private final SettleReconcileValidator validator;
    private final SettleOtherPayableQuery otherPayables;

    /** 台账行集: 期间内每个有实际业务活动 (单侧也算) 的项目×月一行, 月份倒序 + 项目编号升序 */
    public List<ReconcileLedgerRowView> ledger(String from, String to, String month, String project,
            String customer, String industry, String tag, String owner, String invoicingEntity,
            String payerEntity) {
        return ledger(from, to, month, project, customer, industry, tag, owner, invoicingEntity,
                payerEntity, null, null);
    }

    /** 同上, 可选供应商 (供应商侧金额与命中项目) 与经营核算状态筛选 (经营下钻透传当前筛选) */
    public List<ReconcileLedgerRowView> ledger(String from, String to, String month, String project,
            String customer, String industry, String tag, String owner, String invoicingEntity,
            String payerEntity, String supplier, String accountingState) {
        SettlePayableSupport.PeriodRange period = validator.period(from, to, month);
        SettleReconcileSupport.Filters filters = SettleReconcileSupport.Filters.of(project, customer,
                industry, tag, owner, invoicingEntity, payerEntity);
        Long supFilter = SettlePayableSupport.supplierFilter(supplier);
        Set<String> stateProjects = validator.stateProjects(accountingState);
        SettleReconcileSource.Snapshot snap = source.load();
        Set<String> months = Set.copyOf(period.months());
        Map<RowKey, RowAcc> rows = new LinkedHashMap<>();
        collectCustomers(snap, rows, months, filters);
        collectInvoices(snap, rows, months, filters);
        collectReceipts(snap, rows, months, filters);
        collectApplies(snap, rows, months, filters, supFilter);
        collectPaid(snap, rows, months, filters, supFilter);
        collectOtherPayables(snap, rows, months, filters);
        collectInternalBaseCosts(snap, rows, months, filters);
        List<ReconcileLedgerRowView> out = new ArrayList<>();
        for (RowAcc acc : rows.values()) {
            if (supFilter != null && acc.applies.isEmpty() && acc.paid.isEmpty()) {
                continue;
            }
            if (stateProjects != null && !stateProjects.contains(acc.proj)) {
                continue;
            }
            ReconcileLedgerRowView view = viewOf(snap, acc, filters, supFilter);
            if (view != null) {
                out.add(view);
            }
        }
        out.sort(Comparator.comparing(ReconcileLedgerRowView::month, Comparator.reverseOrder())
                .thenComparing(ReconcileLedgerRowView::proj));
        return out;
    }

    private void collectCustomers(SettleReconcileSource.Snapshot snap, Map<RowKey, RowAcc> rows,
            Set<String> months, SettleReconcileSupport.Filters f) {
        for (SettleCustomerEntity head : snap.customerHeaders) {
            String proj = SettleReconcileSupport.projectCode(snap, head.getProjectId());
            String month = OaTexts.text(head.getPeriod());
            if (proj.isEmpty() || !months.contains(month) || !projectMatch(proj, f)) {
                continue;
            }
            rows.computeIfAbsent(new RowKey(proj, month), k -> new RowAcc(proj, month))
                    .headers.add(head);
        }
    }

    private void collectInvoices(SettleReconcileSource.Snapshot snap, Map<RowKey, RowAcc> rows,
            Set<String> months, SettleReconcileSupport.Filters f) {
        for (InvoiceRef inv : snap.invoices) {
            if (!SettleReconcileSupport.invoiceMatches(inv, f.invoicingEntity())) {
                continue;
            }
            String proj = SettleReconcileSupport.projectCode(snap, inv.projectId());
            String month = SettlePayableSupport.monthOf(inv.issuedOn());
            if (proj.isEmpty() || !months.contains(month) || !projectMatch(proj, f)) {
                continue;
            }
            rows.computeIfAbsent(new RowKey(proj, month), k -> new RowAcc(proj, month))
                    .invoices.add(inv);
        }
    }

    private void collectReceipts(SettleReconcileSource.Snapshot snap, Map<RowKey, RowAcc> rows,
            Set<String> months, SettleReconcileSupport.Filters f) {
        for (SettleReconcileSource.ReceiptFact fact : snap.receiptFacts) {
            String proj = SettleReconcileSupport.projectCode(snap, fact.projectId());
            String month = SettlePayableSupport.monthOf(fact.receivedOn());
            if (proj.isEmpty() || !months.contains(month) || !projectMatch(proj, f)) {
                continue;
            }
            rows.computeIfAbsent(new RowKey(proj, month), k -> new RowAcc(proj, month))
                    .receipts.add(fact);
        }
    }

    private void collectApplies(SettleReconcileSource.Snapshot snap, Map<RowKey, RowAcc> rows,
            Set<String> months, SettleReconcileSupport.Filters f, Long supFilter) {
        for (SettleApplyEntity apply : snap.payable.applies) {
            if (!SettleReconcilePayableSupport.settled(apply)
                    && !SettleReconcilePayableSupport.pending(apply)) {
                continue;
            }
            if (!supplierMatches(apply.getSupplierId(), supFilter)
                    || !SettleReconcilePayableSupport.payerMatches(apply.getPayerName(), f.payerEntity())) {
                continue;
            }
            String proj = SettleReconcileSupport.projectCode(snap, apply.getProjectId());
            String month = OaTexts.text(apply.getPeriod());
            if (proj.isEmpty() || !months.contains(month) || !projectMatch(proj, f)) {
                continue;
            }
            rows.computeIfAbsent(new RowKey(proj, month), k -> new RowAcc(proj, month))
                    .applies.add(apply);
        }
    }

    private void collectPaid(SettleReconcileSource.Snapshot snap, Map<RowKey, RowAcc> rows,
            Set<String> months, SettleReconcileSupport.Filters f, Long supFilter) {
        for (SettleBillEntity bill : snap.payable.bills) {
            if (!SettleReconcilePayableSupport.activeBill(bill)
                    || !supplierMatches(bill.getSupplierId(), supFilter)
                    || !SettleReconcilePayableSupport.payerMatches(bill.getPayerName(), f.payerEntity())) {
                continue;
            }
            SettlePayableSupport.PaidOff paid = SettleReconcilePayableSupport.paidOff(snap, bill);
            if (paid == null || !paid.known()) {
                continue;
            }
            String month = SettlePayableSupport.monthOf(paid.date());
            if (!months.contains(month)) {
                continue;
            }
            addPaidLinks(snap, bill, paid, month, rows, f);
        }
    }

    private static boolean supplierMatches(Long supplierId, Long supFilter) {
        return supFilter == null || Objects.equals(supplierId, supFilter);
    }

    private void addPaidLinks(SettleReconcileSource.Snapshot snap, SettleBillEntity bill,
            SettlePayableSupport.PaidOff paid, String month, Map<RowKey, RowAcc> rows,
            SettleReconcileSupport.Filters f) {
        for (SettleBillApplyEntity link : SettleReconcilePayableSupport.billLinks(snap, bill.getId())) {
            SettleApplyEntity apply = snap.payable.applyById.get(link.getApplyId());
            if (apply == null || !SettleReconcilePayableSupport.settled(apply)) {
                continue;
            }
            String proj = SettleReconcileSupport.projectCode(snap, apply.getProjectId());
            if (proj.isEmpty() || !projectMatch(proj, f)) {
                continue;
            }
            RowAcc acc = rows.computeIfAbsent(new RowKey(proj, month), k -> new RowAcc(proj, month));
            acc.paid.add(new PaidEntry(bill, apply, SettleReconcilePayableSupport.applyTotal(snap, apply), paid));
        }
    }
    /** 已终审项目报销按费用归属月并入其他应付 (审批中/驳回不计; 付款不改归属月也不重复计) */
    private void collectOtherPayables(SettleReconcileSource.Snapshot snap, Map<RowKey, RowAcc> rows,
            Set<String> months, SettleReconcileSupport.Filters f) {
        otherPayables.totalsByProjectMonth().forEach((key, amount) -> {
            LedgerProjectRef p = snap.projectById.get(key.projectId());
            String proj = p == null ? "" : OaTexts.text(p.pcode());
            if (proj.isEmpty() || !months.contains(key.month()) || !projectMatch(proj, f)) {
                return;
            }
            rows.computeIfAbsent(new RowKey(proj, key.month()), k -> new RowAcc(proj, k.month()))
                    .otherPayable = amount;
        });
    }

    /** 生效基地内部结算月单按归属月并入内部基地成本 (含 0 元有效月单; 仅内部结算月也进台账) */
    private void collectInternalBaseCosts(SettleReconcileSource.Snapshot snap, Map<RowKey, RowAcc> rows,
            Set<String> months, SettleReconcileSupport.Filters f) {
        for (InternalSettleRef item : snap.internalSettlements) {
            String proj = SettleReconcileSupport.projectCode(snap, item.projectId());
            String month = OaTexts.trim(item.attributionMonth());
            if (proj.isEmpty() || !months.contains(month) || !projectMatch(proj, f)) {
                continue;
            }
            RowAcc acc = rows.computeIfAbsent(new RowKey(proj, month), k -> new RowAcc(proj, month));
            acc.internalBaseCost = OaMoneyUtils.sum(acc.internalBaseCost, OaMoneyUtils.cents(item.amountTotal()));
        }
    }

    private ReconcileLedgerRowView viewOf(SettleReconcileSource.Snapshot snap, RowAcc acc,
            SettleReconcileSupport.Filters f, Long supFilter) {
        LedgerProjectRef project = SettleReconcileSupport.project(snap, acc.proj);
        if (project == null) {
            return null;
        }
        SettleReconcileSupport.Metadata meta = SettleReconcileSupport.metadata(snap, acc.proj,
                acc.month, acc.headers, acc.receipts);
        if (!visible(meta, acc, f)) {
            return null;
        }
        boolean settled = !acc.headers.isEmpty();
        BigDecimal receivable = SettleReconcileSupport.sumHeaders(acc.headers);
        BigDecimal payable = SettleReconcileSupport.sumApplies(snap, acc.applies, true);
        SettleReconcilePayableSupport.Unsettled unsettled =
                SettleReconcilePayableSupport.unsettled(snap, project.pid(), acc.month,
                        f.payerEntity(), supFilter);
        return SettleReconcileSupport.rowView(acc.month, acc.proj, meta, settled, receivable,
                SettleReconcileSupport.sumInvoices(acc.invoices),
                SettleReconcileSupport.sumReceipts(acc.receipts), payable,
                SettleReconcileSupport.sumApplies(snap, acc.applies, false), sumPaid(acc.paid),
                unsettled.amount(), acc.otherPayable, acc.internalBaseCost);
    }

    private static boolean visible(SettleReconcileSupport.Metadata meta, RowAcc acc,
            SettleReconcileSupport.Filters f) {
        if (!SettleReconcileSupport.matches(meta, acc.proj, f)) {
            return false;
        }
        if (!f.invoicingEntity().isEmpty() && acc.invoices.isEmpty()) {
            return false;
        }
        return f.payerEntity().isEmpty() || !acc.applies.isEmpty() || !acc.paid.isEmpty();
    }

    private static boolean projectMatch(String proj, SettleReconcileSupport.Filters f) {
        return f.project().isEmpty() || f.project().equals(proj);
    }

    private static BigDecimal sumPaid(List<PaidEntry> paid) {
        BigDecimal total = BigDecimal.ZERO;
        for (PaidEntry entry : paid) {
            total = total.add(entry.amount());
        }
        return total;
    }

    private record RowKey(String proj, String month) {
    }

    private record PaidEntry(SettleBillEntity bill, SettleApplyEntity apply, BigDecimal amount,
            SettlePayableSupport.PaidOff paid) {
    }

    private static final class RowAcc {
        private final String proj;
        private final String month;
        private final List<SettleCustomerEntity> headers = new ArrayList<>();
        private final List<InvoiceRef> invoices = new ArrayList<>();
        private final List<SettleReconcileSource.ReceiptFact> receipts = new ArrayList<>();
        private final List<SettleApplyEntity> applies = new ArrayList<>();
        private final List<PaidEntry> paid = new ArrayList<>();
        private BigDecimal otherPayable = BigDecimal.ZERO;
        private BigDecimal internalBaseCost = BigDecimal.ZERO;

        RowAcc(String proj, String month) {
            this.proj = proj;
            this.month = month;
        }
    }
}
