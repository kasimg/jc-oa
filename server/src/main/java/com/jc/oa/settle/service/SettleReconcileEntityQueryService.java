package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.dto.ReconcileEntitySummaryView;
import com.jc.oa.settle.dto.ReconcileEntitySummaryView.InvoicingEntityView;
import com.jc.oa.settle.dto.ReconcileEntitySummaryView.PayerEntityView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.InvoiceLinkRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.InvoiceRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.ReceivableRef;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 开票主体 (销项发票 seller_name) 与打款主体 (申请/结算单 payer_name) 独立汇总读服务
 * (GET /api/reconcileEntitySummary, ticket 06 残留补齐 + ticket 09 看板/导出共用):
 * 两维独立归集, 供应商实际未付余额仍只在供应商维度; 非金额角色不出开票主体维度, 项目范围按会话裁行。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleReconcileEntityQueryService {

    private final SettleReconcileSource source;
    private final SettleReconcileValidator validator;
    private final RoleViewSource roleViews;
    private final ProjectRowsSource projectRows;
    private final PointGate pointGate;

    public ReconcileEntitySummaryView entitySummary(String from, String to, String month,
            String project, String customer, String invoicingEntity, String payerEntity) {
        SettlePayableSupport.PeriodRange period = validator.period(from, to, month);
        String projFilter = validator.clean(project);
        String custFilter = validator.clean(customer);
        String invFilter = validator.clean(invoicingEntity);
        String payerFilter = validator.clean(payerEntity);
        RoleView role = roleViews.current();
        if (role == null) {
            return new ReconcileEntitySummaryView(period.from(), period.to(), List.of(), List.of());
        }
        Set<String> visible = visibleProjects(role);
        SettleReconcileSource.Snapshot snap = source.load();
        Set<String> months = Set.copyOf(period.months());
        boolean money = role.money() && !role.supplierSession();
        List<InvoicingEntityView> invoicing = money ? invoicing(snap, months, projFilter, custFilter,
                invFilter, visible) : List.of();
        List<PayerEntityView> payers = payer(snap, period, months, projFilter, custFilter,
                payerFilter, visible);
        return new ReconcileEntitySummaryView(period.from(), period.to(), invoicing, payers);
    }

    private Set<String> visibleProjects(RoleView role) {
        if (pointGate.holds(ProjectTabScopeRules.TAB_ALL)) {
            return null;
        }
        return ProjectTabScopeRules.visibleProjectIds(projectRows.projectRows(),
                role.nickname(), pointGate.heldPoints());
    }

    private List<InvoicingEntityView> invoicing(SettleReconcileSource.Snapshot snap,
            Set<String> months, String projFilter, String custFilter, String invFilter,
            Set<String> visible) {
        Map<Long, ReceivableRef> arByInvoice = receivableByInvoice(snap);
        Map<String, InvAcc> accs = new LinkedHashMap<>();
        for (InvoiceRef inv : snap.invoices) {
            if (!months.contains(SettlePayableSupport.monthOf(inv.issuedOn()))
                    || !SettleReconcileSupport.invoiceMatches(inv, invFilter)) {
                continue;
            }
            LedgerProjectRef project = snap.projectById.get(inv.projectId());
            if (!inScope(project, projFilter, custFilter, visible)) {
                continue;
            }
            String entity = OaTexts.text(inv.sellerName());
            String taxId = OaTexts.text(inv.sellerTaxId());
            InvAcc acc = accs.computeIfAbsent(entity + "|" + taxId, k -> new InvAcc(entity, taxId));
            acc.invoiceCount++;
            acc.invoiceAmount = acc.invoiceAmount.add(OaTexts.nvl(inv.amountIncl()));
            acc.linkedAmount = acc.linkedAmount.add(linkTotal(snap, inv.id()));
            ReceivableRef ar = arByInvoice.get(inv.id());
            if (ar != null) {
                acc.receivableAmount = acc.receivableAmount.add(OaTexts.nvl(ar.amount()));
                acc.receivedAmount = acc.receivedAmount.add(receiptsOf(snap, ar.id(), months));
            }
        }
        List<InvoicingEntityView> out = new ArrayList<>();
        for (InvAcc acc : accs.values()) {
            out.add(new InvoicingEntityView(acc.entity, acc.taxId, acc.invoiceCount,
                    SettleMapping.moneyOut(acc.invoiceAmount),
                    SettleMapping.moneyOut(acc.linkedAmount),
                    SettleMapping.moneyOut(acc.receivableAmount),
                    SettleMapping.moneyOut(acc.receivedAmount)));
        }
        out.sort(Comparator.comparing(InvoicingEntityView::entity)
                .thenComparing(InvoicingEntityView::taxId));
        return out;
    }

    private static Map<Long, ReceivableRef> receivableByInvoice(SettleReconcileSource.Snapshot snap) {
        Map<Long, ReceivableRef> out = new LinkedHashMap<>();
        for (ReceivableRef r : snap.receivables) {
            if (r.invoiceId() != null) {
                out.putIfAbsent(r.invoiceId(), r);
            }
        }
        return out;
    }

    private static BigDecimal linkTotal(SettleReconcileSource.Snapshot snap, Long invoiceId) {
        BigDecimal total = BigDecimal.ZERO;
        for (InvoiceLinkRef link : snap.linksByInvoice.getOrDefault(invoiceId, List.of())) {
            total = total.add(OaTexts.nvl(link.linkAmount()));
        }
        return total;
    }

    private static BigDecimal receiptsOf(SettleReconcileSource.Snapshot snap, Long receivableId,
            Set<String> months) {
        BigDecimal total = BigDecimal.ZERO;
        for (SettleReconcileSource.ReceiptFact fact : snap.receiptFacts) {
            if (receivableId.equals(fact.receivableId())
                    && months.contains(SettlePayableSupport.monthOf(fact.receivedOn()))) {
                total = total.add(OaTexts.nvl(fact.amount()));
            }
        }
        return total;
    }

    private List<PayerEntityView> payer(SettleReconcileSource.Snapshot snap,
            SettlePayableSupport.PeriodRange period, Set<String> months, String projFilter,
            String custFilter, String payerFilter, Set<String> visible) {
        Map<String, PayAcc> accs = new LinkedHashMap<>();
        collectApplyTotals(snap, accs, months, projFilter, custFilter, payerFilter, visible);
        collectBills(snap, accs, period, months, projFilter, custFilter, payerFilter, visible);
        List<PayerEntityView> out = new ArrayList<>();
        for (PayAcc acc : accs.values()) {
            out.add(new PayerEntityView(acc.payer, acc.settledCount,
                    SettleMapping.moneyOut(acc.settled), SettleMapping.moneyOut(acc.pending),
                    acc.billCount, SettleMapping.moneyOut(acc.billAmount),
                    SettleMapping.moneyOut(acc.paidInPeriod),
                    SettleMapping.moneyOut(acc.paidOff),
                    SettleMapping.moneyOut(acc.billUnpaid)));
        }
        out.sort(Comparator.comparing(PayerEntityView::payer));
        return out;
    }

    private void collectApplyTotals(SettleReconcileSource.Snapshot snap, Map<String, PayAcc> accs,
            Set<String> months, String projFilter, String custFilter, String payerFilter,
            Set<String> visible) {
        for (SettleApplyEntity apply : snap.payable.applies) {
            if (!months.contains(OaTexts.text(apply.getPeriod()))
                    || !SettleReconcilePayableSupport.payerMatches(apply.getPayerName(), payerFilter)) {
                continue;
            }
            LedgerProjectRef project = snap.projectById.get(apply.getProjectId());
            if (!inScope(project, projFilter, custFilter, visible)) {
                continue;
            }
            PayAcc acc = acc(accs, apply.getPayerName());
            BigDecimal amount = SettleReconcilePayableSupport.applyTotal(snap, apply);
            if (SettleReconcilePayableSupport.settled(apply)) {
                acc.settledCount++;
                acc.settled = acc.settled.add(amount);
            } else if (SettleReconcilePayableSupport.pending(apply)) {
                acc.pending = acc.pending.add(amount);
            }
        }
    }

    private void collectBills(SettleReconcileSource.Snapshot snap, Map<String, PayAcc> accs,
            SettlePayableSupport.PeriodRange period, Set<String> months, String projFilter,
            String custFilter, String payerFilter, Set<String> visible) {
        for (SettleBillEntity bill : snap.payable.bills) {
            if (!SettleReconcilePayableSupport.activeBill(bill)
                    || !SettleReconcilePayableSupport.payerMatches(bill.getPayerName(), payerFilter)
                    || !billInScope(snap, bill, projFilter, custFilter, visible)) {
                continue;
            }
            PayAcc acc = acc(accs, bill.getPayerName());
            List<SettleBillPaymentEntity> pays = SettleReconcilePayableSupport.payments(snap, bill.getId());
            acc.billCount++;
            acc.billAmount = acc.billAmount.add(OaTexts.nvl(bill.getAmount()));
            acc.paidInPeriod = acc.paidInPeriod.add(paidInPeriod(pays, period));
            SettlePayableSupport.PaidOff paid = SettleReconcilePayableSupport.paidOff(snap, bill);
            if (paid != null && paid.known()
                    && months.contains(SettlePayableSupport.monthOf(paid.date()))) {
                acc.paidOff = acc.paidOff.add(OaTexts.nvl(bill.getAmount()));
            }
            acc.billUnpaid = acc.billUnpaid.add(
                    SettlePayableSupport.unpaidAsOf(bill, pays, period.toEnd()));
        }
    }

    private static BigDecimal paidInPeriod(List<SettleBillPaymentEntity> pays,
            SettlePayableSupport.PeriodRange period) {
        BigDecimal total = BigDecimal.ZERO;
        for (SettleBillPaymentEntity p : pays) {
            if (p.getPayDate() != null && !p.getPayDate().isBefore(period.fromStart())
                    && !p.getPayDate().isAfter(period.toEnd())) {
                total = total.add(OaTexts.nvl(p.getAmount()));
            }
        }
        return total;
    }

    private static boolean billInScope(SettleReconcileSource.Snapshot snap, SettleBillEntity bill,
            String projFilter, String custFilter, Set<String> visible) {
        List<SettleBillApplyEntity> links = SettleReconcilePayableSupport.billLinks(snap, bill.getId());
        if (links.isEmpty()) {
            return projFilter.isEmpty() && custFilter.isEmpty() && visible == null;
        }
        for (SettleBillApplyEntity link : links) {
            SettleApplyEntity apply = snap.payable.applyById.get(link.getApplyId());
            if (apply != null && inScope(snap.projectById.get(apply.getProjectId()),
                    projFilter, custFilter, visible)) {
                return true;
            }
        }
        return false;
    }

    private static boolean inScope(LedgerProjectRef p, String projFilter, String custFilter,
            Set<String> visible) {
        if (!SettleReconcileSupport.projectMatches(p, projFilter, custFilter)) {
            return false;
        }
        return visible == null || visible.contains(OaTexts.text(p.pcode()));
    }

    private static PayAcc acc(Map<String, PayAcc> accs, String payerName) {
        String payer = OaTexts.text(payerName);
        return accs.computeIfAbsent(payer, k -> new PayAcc(payer));
    }

    private static final class InvAcc {
        private final String entity;
        private final String taxId;
        private int invoiceCount;
        private BigDecimal invoiceAmount = BigDecimal.ZERO;
        private BigDecimal linkedAmount = BigDecimal.ZERO;
        private BigDecimal receivableAmount = BigDecimal.ZERO;
        private BigDecimal receivedAmount = BigDecimal.ZERO;

        InvAcc(String entity, String taxId) {
            this.entity = entity;
            this.taxId = taxId;
        }
    }

    private static final class PayAcc {
        private final String payer;
        private int settledCount;
        private BigDecimal settled = BigDecimal.ZERO;
        private BigDecimal pending = BigDecimal.ZERO;
        private int billCount;
        private BigDecimal billAmount = BigDecimal.ZERO;
        private BigDecimal paidInPeriod = BigDecimal.ZERO;
        private BigDecimal paidOff = BigDecimal.ZERO;
        private BigDecimal billUnpaid = BigDecimal.ZERO;

        PayAcc(String payer) {
            this.payer = payer;
        }
    }
}
