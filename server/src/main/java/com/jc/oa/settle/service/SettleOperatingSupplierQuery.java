package com.jc.oa.settle.service;

import static com.jc.oa.settle.service.SettleOperatingSupplierSupport.acc;
import static com.jc.oa.settle.service.SettleOperatingSupplierSupport.links;
import static com.jc.oa.settle.service.SettleOperatingSupplierSupport.num;
import static com.jc.oa.settle.service.SettleOperatingSupplierSupport.payments;
import static com.jc.oa.settle.service.SettleOperatingSupplierSupport.projectCode;
import static com.jc.oa.settle.service.SettleOperatingSupplierSupport.projectOk;
import static com.jc.oa.settle.service.SettleOperatingSupplierSupport.projectOkAny;
import static com.jc.oa.settle.service.SettleOperatingSupplierSupport.supCode;
import static com.jc.oa.settle.service.SettleOperatingSupplierSupport.supplierMatch;
import static com.jc.oa.settle.service.SettleOperatingSupplierSupport.supplierName;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.dto.SettleSupplierBalanceView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.service.SettleOperatingSupplierSupport.Acc;
import com.jc.oa.settle.service.SettleOperatingSupplierSupport.SupplierFacts;
import com.jc.oa.settle.service.SettleOperatingSupplierSupport.SupplierRow;
import com.jc.oa.settle.service.SettleOperatingSupplierSupport.Totals;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 经营分析供应商口径聚合 (ticket 08): 三口径严格分开 ——
 * ① 逐笔供应商实付现金: 按每笔付款实际打款日归集 (含红冲负数);
 * ② 供应商实付 (项目口径): 整单付清月按挂单申请项目明细一次性归入, 付清前为零;
 * ③ 供应商实际未付余额: 截至期末真实未付 (复用 settleSupplierBalances.actualUnpaidBalance),
 * 不拿项目未付清结算金额相加代替; 供应商应付按已结算申请周期月, 待结算单列。
 * 实际未付余额只在供应商维度汇总, 不向项目分摊。
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class SettleOperatingSupplierQuery {

    private final SettleSupplierBalancesQueryService supplierBalancesService;

    SupplierFacts compute(SettleReconcileSource.Snapshot snap,
            SettleOperatingPeriodSupport.PeriodSpec spec, String supplierRaw, String payerRaw,
            String projectFilter, Set<String> allowedProjects) {
        Long supFilter = SettlePayableSupport.supplierFilter(supplierRaw);
        String payerFilter = SettlePayableSupport.payerFilter(payerRaw);
        Map<String, Acc> accs = new LinkedHashMap<>();
        Set<String> touched = new LinkedHashSet<>();
        Map<String, Set<String>> cashMonths = new LinkedHashMap<>();
        collectApplies(snap, spec, supFilter, payerFilter, projectFilter, allowedProjects, accs,
                touched);
        collectPaidProject(snap, spec, supFilter, payerFilter, projectFilter, allowedProjects, accs,
                touched);
        collectPaidCash(snap, spec, supFilter, payerFilter, projectFilter, allowedProjects, accs,
                touched, cashMonths);
        Totals totals = collectActualUnpaid(spec, supplierRaw, payerRaw, projectFilter,
                allowedProjects, accs);
        return build(accs, totals, touched, cashMonths);
    }

    private void collectApplies(SettleReconcileSource.Snapshot snap,
            SettleOperatingPeriodSupport.PeriodSpec spec, Long supFilter, String payerFilter,
            String projectFilter, Set<String> allowedProjects, Map<String, Acc> accs,
            Set<String> touched) {
        Set<String> months = Set.copyOf(spec.months());
        for (SettleApplyEntity apply : snap.payable.applies) {
            boolean settled = SettleReconcilePayableSupport.settled(apply);
            boolean pending = SettleReconcilePayableSupport.pending(apply);
            if (!settled && !pending) {
                continue;
            }
            String month = OaTexts.text(apply.getPeriod());
            if (!months.contains(month) || !supplierMatch(apply.getSupplierId(), supFilter)
                    || !SettleReconcilePayableSupport.payerMatches(apply.getPayerName(), payerFilter)) {
                continue;
            }
            String proj = projectCode(snap, apply.getProjectId());
            if (!projectOk(proj, projectFilter, allowedProjects)) {
                continue;
            }
            Acc row = acc(accs, supCode(snap, apply.getSupplierId()),
                    supplierName(snap, apply.getSupplierId(), apply.getSupplierName()));
            BigDecimal amount = SettleReconcilePayableSupport.applyTotal(snap, apply);
            if (settled) {
                row.addSettled(amount);
            } else {
                row.addPending(amount);
            }
            touched.add(proj);
        }
    }

    private void collectPaidProject(SettleReconcileSource.Snapshot snap,
            SettleOperatingPeriodSupport.PeriodSpec spec, Long supFilter, String payerFilter,
            String projectFilter, Set<String> allowedProjects, Map<String, Acc> accs,
            Set<String> touched) {
        Set<String> months = Set.copyOf(spec.months());
        for (SettleBillEntity bill : snap.payable.bills) {
            if (paidBillInMonths(snap, bill, supFilter, payerFilter, months)) {
                addPaidProjectLinks(snap, bill, projectFilter, allowedProjects, accs, touched);
            }
        }
    }

    private boolean paidBillInMonths(SettleReconcileSource.Snapshot snap, SettleBillEntity bill,
            Long supFilter, String payerFilter, Set<String> months) {
        if (!SettlePayableSupport.activeBill(bill) || !supplierMatch(bill.getSupplierId(), supFilter)
                || !SettleReconcilePayableSupport.payerMatches(bill.getPayerName(), payerFilter)) {
            return false;
        }
        SettlePayableSupport.PaidOff paid = SettlePayableSupport.paidOff(bill,
                payments(snap, bill.getId()));
        return paid != null && paid.known()
                && months.contains(SettlePayableSupport.monthOf(paid.date()));
    }

    private void addPaidProjectLinks(SettleReconcileSource.Snapshot snap, SettleBillEntity bill,
            String projectFilter, Set<String> allowedProjects, Map<String, Acc> accs,
            Set<String> touched) {
        for (SettleBillApplyEntity link : links(snap, bill.getId())) {
            SettleApplyEntity apply = snap.payable.applyById.get(link.getApplyId());
            if (apply == null || !SettleReconcilePayableSupport.settled(apply)) {
                continue;
            }
            String proj = projectCode(snap, apply.getProjectId());
            if (!projectOk(proj, projectFilter, allowedProjects)) {
                continue;
            }
            acc(accs, supCode(snap, bill.getSupplierId()),
                    supplierName(snap, bill.getSupplierId(), bill.getSupplierName()))
                    .addPaidProject(SettleReconcilePayableSupport.applyTotal(snap, apply));
            touched.add(proj);
        }
    }

    private void collectPaidCash(SettleReconcileSource.Snapshot snap,
            SettleOperatingPeriodSupport.PeriodSpec spec, Long supFilter, String payerFilter,
            String projectFilter, Set<String> allowedProjects, Map<String, Acc> accs,
            Set<String> touched, Map<String, Set<String>> cashMonths) {
        for (SettleBillEntity bill : snap.payable.bills) {
            if (cashBillEligible(snap, bill, supFilter, payerFilter, projectFilter, allowedProjects)) {
                addBillPayments(snap, bill, spec, projectFilter, allowedProjects, accs, touched,
                        cashMonths);
            }
        }
    }

    private boolean cashBillEligible(SettleReconcileSource.Snapshot snap, SettleBillEntity bill,
            Long supFilter, String payerFilter, String projectFilter, Set<String> allowedProjects) {
        if (!SettlePayableSupport.activeBill(bill) || !supplierMatch(bill.getSupplierId(), supFilter)
                || !SettleReconcilePayableSupport.payerMatches(bill.getPayerName(), payerFilter)) {
            return false;
        }
        return projectOkAny(projectFilter, allowedProjects)
                || !billProjects(snap, bill.getId(), projectFilter, allowedProjects).isEmpty();
    }

    private void addBillPayments(SettleReconcileSource.Snapshot snap, SettleBillEntity bill,
            SettleOperatingPeriodSupport.PeriodSpec spec, String projectFilter,
            Set<String> allowedProjects, Map<String, Acc> accs, Set<String> touched,
            Map<String, Set<String>> cashMonths) {
        // shortcut: 部分付款无法拆分到项目, 项目/客户/负责人筛选按「结算单挂单项目命中即整笔计入」口径
        List<String> billProjects = billProjects(snap, bill.getId(), projectFilter, allowedProjects);
        Acc row = acc(accs, supCode(snap, bill.getSupplierId()),
                supplierName(snap, bill.getSupplierId(), bill.getSupplierName()));
        for (SettleBillPaymentEntity payment : payments(snap, bill.getId())) {
            if (!SettleOperatingPeriodSupport.within(payment.getPayDate(), spec)) {
                continue;
            }
            row.addPaidCash(OaTexts.nvl(payment.getAmount()));
            String month = SettleOperatingPeriodSupport.monthOf(payment.getPayDate());
            for (String proj : billProjects) {
                touched.add(proj);
                cashMonths.computeIfAbsent(proj, k -> new LinkedHashSet<>()).add(month);
            }
        }
    }

    private List<String> billProjects(SettleReconcileSource.Snapshot snap, Long billId,
            String projectFilter, Set<String> allowedProjects) {
        List<String> out = new ArrayList<>();
        for (SettleBillApplyEntity link : links(snap, billId)) {
            SettleApplyEntity apply = snap.payable.applyById.get(link.getApplyId());
            if (apply == null) {
                continue;
            }
            String proj = projectCode(snap, apply.getProjectId());
            if (!proj.isEmpty() && projectOk(proj, projectFilter, allowedProjects)
                    && !out.contains(proj)) {
                out.add(proj);
            }
        }
        return out;
    }

    private Totals collectActualUnpaid(SettleOperatingPeriodSupport.PeriodSpec spec,
            String supplierRaw, String payerRaw, String projectFilter, Set<String> allowedProjects,
            Map<String, Acc> accs) {
        List<SettleSupplierBalanceView> balances = supplierBalancesService.supplierBalances(
                new SettleSupplierBalanceQuery(null, null, spec.to(),
                        supplierRaw, payerRaw, projectFilter, null, allowedProjects));
        BigDecimal actual = BigDecimal.ZERO;
        BigDecimal billUnpaid = BigDecimal.ZERO;
        BigDecimal unbilled = BigDecimal.ZERO;
        BigDecimal formed = BigDecimal.ZERO;
        BigDecimal partial = BigDecimal.ZERO;
        for (SettleSupplierBalanceView view : balances) {
            BigDecimal vUnpaid = num(view.actualUnpaidBalance());
            BigDecimal vBill = num(view.billUnpaidBalance());
            BigDecimal vUnbilled = num(view.unbilledSettled());
            BigDecimal vFormed = num(view.formedUnpaid());
            BigDecimal vPartial = num(view.partialRemaining());
            Acc row = acc(accs, OaTexts.text(view.sup()), OaTexts.text(view.supplierName()));
            row.addActualUnpaid(vUnpaid);
            row.addBillUnpaid(vBill);
            row.addUnbilled(vUnbilled);
            row.addFormed(vFormed);
            row.addPartial(vPartial);
            actual = actual.add(vUnpaid);
            billUnpaid = billUnpaid.add(vBill);
            unbilled = unbilled.add(vUnbilled);
            formed = formed.add(vFormed);
            partial = partial.add(vPartial);
        }
        return new Totals(OaMoneyUtils.cents(actual), OaMoneyUtils.cents(billUnpaid),
                OaMoneyUtils.cents(unbilled), OaMoneyUtils.cents(formed), OaMoneyUtils.cents(partial));
    }

    private SupplierFacts build(Map<String, Acc> accs, Totals totals, Set<String> touched,
            Map<String, Set<String>> cashMonths) {
        Map<String, SupplierRow> bySup = new LinkedHashMap<>();
        BigDecimal paidProjectTotal = BigDecimal.ZERO;
        BigDecimal paidCashTotal = BigDecimal.ZERO;
        for (Map.Entry<String, Acc> entry : accs.entrySet()) {
            SupplierRow row = entry.getValue().toRow(entry.getKey());
            if (row.settledPayable().signum() == 0 && row.pendingTotal().signum() == 0
                    && row.paidProject().signum() == 0 && row.paidCash().signum() == 0
                    && row.actualUnpaid().signum() == 0) {
                continue;
            }
            bySup.put(entry.getKey(), row);
            paidProjectTotal = paidProjectTotal.add(row.paidProject());
            paidCashTotal = paidCashTotal.add(row.paidCash());
        }
        return new SupplierFacts(bySup, OaMoneyUtils.cents(paidProjectTotal),
                OaMoneyUtils.cents(paidCashTotal), totals.actualUnpaid(), totals.billUnpaid(),
                totals.unbilled(), totals.formed(), totals.partial(), touched, cashMonths);
    }
}
