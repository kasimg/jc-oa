package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 供应商三口径聚合共用的记录与静态取值帮手 (ticket 08). */
final class SettleOperatingSupplierSupport {

    private SettleOperatingSupplierSupport() {
    }

    record SupplierRow(String sup, String supplierName, BigDecimal settledPayable,
            BigDecimal pendingTotal, BigDecimal paidProject, BigDecimal paidCash,
            BigDecimal actualUnpaid, BigDecimal billUnpaid, BigDecimal unbilledSettled,
            BigDecimal formedUnpaid, BigDecimal partialRemaining) {
    }

    static final class SupplierFacts {
        private final Map<String, SupplierRow> bySup;
        private final BigDecimal paidProjectTotal;
        private final BigDecimal paidCashTotal;
        private final BigDecimal actualUnpaidTotal;
        private final BigDecimal billUnpaidTotal;
        private final BigDecimal unbilledTotal;
        private final BigDecimal formedTotal;
        private final BigDecimal partialTotal;
        private final Set<String> projectsTouched;
        private final Map<String, Set<String>> cashMonthsByProject;

        SupplierFacts(Map<String, SupplierRow> bySup, BigDecimal paidProjectTotal,
                BigDecimal paidCashTotal, BigDecimal actualUnpaidTotal, BigDecimal billUnpaidTotal,
                BigDecimal unbilledTotal, BigDecimal formedTotal, BigDecimal partialTotal,
                Set<String> projectsTouched, Map<String, Set<String>> cashMonthsByProject) {
            this.bySup = bySup;
            this.paidProjectTotal = paidProjectTotal;
            this.paidCashTotal = paidCashTotal;
            this.actualUnpaidTotal = actualUnpaidTotal;
            this.billUnpaidTotal = billUnpaidTotal;
            this.unbilledTotal = unbilledTotal;
            this.formedTotal = formedTotal;
            this.partialTotal = partialTotal;
            this.projectsTouched = projectsTouched;
            this.cashMonthsByProject = cashMonthsByProject;
        }

        Map<String, SupplierRow> bySup() {
            return bySup;
        }

        BigDecimal paidProjectTotal() {
            return paidProjectTotal;
        }

        BigDecimal paidCashTotal() {
            return paidCashTotal;
        }

        BigDecimal actualUnpaidTotal() {
            return actualUnpaidTotal;
        }

        BigDecimal billUnpaidTotal() {
            return billUnpaidTotal;
        }

        BigDecimal unbilledTotal() {
            return unbilledTotal;
        }

        BigDecimal formedTotal() {
            return formedTotal;
        }

        BigDecimal partialTotal() {
            return partialTotal;
        }

        Set<String> projectsTouched() {
            return projectsTouched;
        }

        Map<String, Set<String>> cashMonthsByProject() {
            return cashMonthsByProject;
        }
    }

    record Totals(BigDecimal actualUnpaid, BigDecimal billUnpaid, BigDecimal unbilled,
            BigDecimal formed, BigDecimal partial) {
    }

    static List<SettleBillPaymentEntity> payments(SettleReconcileSource.Snapshot snap, Long billId) {
        return snap.payable.paymentsByBill.getOrDefault(billId, List.of());
    }

    static List<SettleBillApplyEntity> links(SettleReconcileSource.Snapshot snap, Long billId) {
        return snap.payable.linksByBill.getOrDefault(billId, List.of());
    }

    static String projectCode(SettleReconcileSource.Snapshot snap, Long projectId) {
        LedgerProjectRef p = projectId == null ? null : snap.projectById.get(projectId);
        return p == null ? EMPTY : OaTexts.text(p.pcode());
    }

    static String supCode(SettleReconcileSource.Snapshot snap, Long supplierId) {
        return supplierId == null ? EMPTY : snap.supplierCodes.getOrDefault(supplierId, EMPTY);
    }

    static String supplierName(SettleReconcileSource.Snapshot snap, Long supplierId, String fallback) {
        String name = supplierId == null ? EMPTY : snap.payable.supplierNames.getOrDefault(supplierId, EMPTY);
        return name.isEmpty() ? OaTexts.text(fallback) : name;
    }

    static boolean supplierMatch(Long supplierId, Long supFilter) {
        return supFilter == null || Objects.equals(supplierId, supFilter);
    }

    static boolean projectOk(String proj, String projectFilter, Set<String> allowedProjects) {
        if (proj.isEmpty()) {
            return false;
        }
        if (!projectFilter.isEmpty() && !projectFilter.equals(proj)) {
            return false;
        }
        return allowedProjects == null || allowedProjects.contains(proj);
    }

    static boolean projectOkAny(String projectFilter, Set<String> allowedProjects) {
        return projectFilter.isEmpty() && allowedProjects == null;
    }

    static BigDecimal num(String value) {
        BigDecimal v = OaTexts.num(value);
        return v == null ? BigDecimal.ZERO : v;
    }

    static Acc acc(Map<String, Acc> accs, String sup, String name) {
        return accs.computeIfAbsent(sup, k -> new Acc(name));
    }

    static final class Acc {
        private final String supplierName;
        private BigDecimal settledPayable = BigDecimal.ZERO;
        private BigDecimal pendingTotal = BigDecimal.ZERO;
        private BigDecimal paidProject = BigDecimal.ZERO;
        private BigDecimal paidCash = BigDecimal.ZERO;
        private BigDecimal actualUnpaid = BigDecimal.ZERO;
        private BigDecimal billUnpaid = BigDecimal.ZERO;
        private BigDecimal unbilledSettled = BigDecimal.ZERO;
        private BigDecimal formedUnpaid = BigDecimal.ZERO;
        private BigDecimal partialRemaining = BigDecimal.ZERO;

        Acc(String supplierName) {
            this.supplierName = supplierName;
        }

        String supplierName() {
            return supplierName;
        }

        void addSettled(BigDecimal value) {
            settledPayable = settledPayable.add(value);
        }

        void addPending(BigDecimal value) {
            pendingTotal = pendingTotal.add(value);
        }

        void addPaidProject(BigDecimal value) {
            paidProject = paidProject.add(value);
        }

        void addPaidCash(BigDecimal value) {
            paidCash = paidCash.add(value);
        }

        void addActualUnpaid(BigDecimal value) {
            actualUnpaid = actualUnpaid.add(value);
        }

        void addBillUnpaid(BigDecimal value) {
            billUnpaid = billUnpaid.add(value);
        }

        void addUnbilled(BigDecimal value) {
            unbilledSettled = unbilledSettled.add(value);
        }

        void addFormed(BigDecimal value) {
            formedUnpaid = formedUnpaid.add(value);
        }

        void addPartial(BigDecimal value) {
            partialRemaining = partialRemaining.add(value);
        }

        SupplierRow toRow(String sup) {
            return new SupplierRow(sup, supplierName, settledPayable, pendingTotal, paidProject,
                    paidCash, actualUnpaid, billUnpaid, unbilledSettled, formedUnpaid,
                    partialRemaining);
        }
    }
}
