package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.InvoiceRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import com.jc.oa.settle.service.SettleOperatingSupplierSupport.SupplierFacts;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 经营分析取数范围辅助 (ticket 08): 项目全周期数据边界 (月范围) 与现金候选项目集收集. */
final class SettleOperatingBoundsSupport {

    private SettleOperatingBoundsSupport() {
    }

    static Set<Long> cashCandidates(SettleReconcileSource.Snapshot snap,
            List<ReconcileLedgerRowView> ledgerRows, Map<Long, Set<String>> expenseCashMonths,
            SupplierFacts supplierFacts) {
        Set<Long> candidates = new LinkedHashSet<>(expenseCashMonths.keySet());
        for (ReconcileLedgerRowView row : ledgerRows) {
            addPid(candidates, snap, OaTexts.text(row.proj()));
        }
        for (String code : supplierFacts.cashMonthsByProject().keySet()) {
            addPid(candidates, snap, code);
        }
        return candidates;
    }

    private static void addPid(Set<Long> candidates, SettleReconcileSource.Snapshot snap, String code) {
        LedgerProjectRef p = snap.projectByCode.get(code);
        if (p != null && p.pid() != null) {
            candidates.add(p.pid());
        }
    }

    /** 全周期数据边界: [最早已发生业务月, 最晚已发生业务月]; 无数据回 ["",""] */
    static String[] bounds(SettleReconcileSource.Snapshot snap, Set<String> otherMonths,
            Set<String> expenseMonths) {
        Set<String> months = new LinkedHashSet<>();
        addCoreMonths(snap, months);
        addBillMonths(snap, months);
        addOtherMonths(otherMonths, expenseMonths, months);
        return monthRange(months);
    }

    private static void addCoreMonths(SettleReconcileSource.Snapshot snap, Set<String> months) {
        for (var head : snap.customerHeaders) {
            addMonth(months, head.getPeriod());
        }
        for (var apply : snap.payable.applies) {
            addMonth(months, apply.getPeriod());
        }
        for (InvoiceRef inv : snap.invoices) {
            addMonth(months, SettleOperatingPeriodSupport.monthOf(inv.issuedOn()));
        }
        for (var fact : snap.receiptFacts) {
            addMonth(months, SettleOperatingPeriodSupport.monthOf(fact.receivedOn()));
        }
        for (var internal : snap.internalSettlements) {
            addMonth(months, internal.attributionMonth());
        }
    }

    private static void addBillMonths(SettleReconcileSource.Snapshot snap, Set<String> months) {
        for (SettleBillEntity bill : snap.payable.bills) {
            addMonth(months, bill.getPayMonth());
            for (SettleBillPaymentEntity payment : snap.payable.paymentsByBill
                    .getOrDefault(bill.getId(), List.of())) {
                addMonth(months, SettleOperatingPeriodSupport.monthOf(payment.getPayDate()));
            }
        }
    }

    private static void addOtherMonths(Set<String> otherMonths, Set<String> expenseMonths,
            Set<String> months) {
        for (String month : otherMonths) {
            addMonth(months, month);
        }
        for (String month : expenseMonths) {
            addMonth(months, month);
        }
    }

    private static String[] monthRange(Set<String> months) {
        if (months.isEmpty()) {
            return new String[] {"", ""};
        }
        String min = null;
        String max = null;
        for (String m : months) {
            if (min == null || m.compareTo(min) < 0) {
                min = m;
            }
            if (max == null || m.compareTo(max) > 0) {
                max = m;
            }
        }
        return new String[] {min, max};
    }

    private static void addMonth(Set<String> months, String month) {
        String value = OaTexts.trim(month);
        if (!value.isEmpty()) {
            months.add(value);
        }
    }
}
