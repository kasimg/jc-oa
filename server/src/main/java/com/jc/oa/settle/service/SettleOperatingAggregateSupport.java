package com.jc.oa.settle.service;

import com.jc.oa.accounting.dto.ProjectForecastRowView;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import com.jc.oa.settle.service.SettleOperatingFactSupport.Acc;
import com.jc.oa.settle.service.SettleOperatingPeriodSupport.PeriodSpec;
import com.jc.oa.settle.service.SettleOperatingSupplierSupport.SupplierFacts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 经营分析项目事实装配 (ticket 08):
 * 已确认发生额复用项目月度对账台账行 (逐分同源), 客户侧缺失保留 null 不按零判亏损;
 * 待收待付余额取期末; 实际收付按实际到账/付款日; 归属元数据沿用业务发生时快照, 历史未知标待核实;
 * 统计期命中所有有业务发生的项目 (含早期开工存量与仅现金实付项目), 全期预估整项只挂一次.
 */
final class SettleOperatingAggregateSupport {

    private SettleOperatingAggregateSupport() {
    }

    record Filters(String project, String customer, String industry, String owner, String supplier,
            String payer, String accountingState) {

        static Filters of(String project, String customer, String industry, String owner,
                String supplier, String payer, String accountingStateRaw) {
            String state = OaTexts.trim(accountingStateRaw);
            if (!state.isEmpty() && !SettleOperatingConstants.ACCOUNTING_STATES.contains(state)) {
                throw com.jc.oa.settle.SettleErrorCode.FORM_INVALID.of();
            }
            return new Filters(OaTexts.trim(project), OaTexts.trim(customer), OaTexts.trim(industry),
                    OaTexts.trim(owner), OaTexts.trim(supplier), OaTexts.trim(payer), state);
        }

        SettleReconcileSupport.Filters ledgerFilters() {
            return SettleReconcileSupport.Filters.of(project, customer, industry, "", owner, "", payer);
        }
    }

    record MonthSlice(String month, SettleReconcileSupport.Metadata meta,
            BigDecimal projectReceivable, BigDecimal ourInvoiced, BigDecimal customerReceived,
            BigDecimal supplierPayable, BigDecimal pendingTotal, BigDecimal supplierPaid,
            BigDecimal otherPayable, BigDecimal projectPayable, BigDecimal internalBaseCost,
            BigDecimal dualDiff, BigDecimal projectBalance, boolean customerSettled) {
    }

    record ProjectFact(String proj, String projectName, SettleReconcileSupport.Metadata meta,
            List<MonthSlice> slices, List<String> businessMonths, BigDecimal projectReceivable,
            BigDecimal ourInvoiced, BigDecimal customerReceived, BigDecimal supplierPayable,
            BigDecimal pendingTotal, BigDecimal supplierPaid, BigDecimal otherPayable,
            BigDecimal projectPayable, BigDecimal internalBaseCost, BigDecimal dualDiff,
            BigDecimal projectBalance, BigDecimal customerUnreceived, BigDecimal projectUnsettled,
            BigDecimal expenseCashPaid, BigDecimal reimCashPaid, BigDecimal overdueAmount,
            boolean customerSettled, boolean settlementMissing,
            List<String> missingSettlementMonths, boolean loss, boolean costOverForecast,
            boolean overdueCollection, int overdueCount, int overdueDays,
            int pendingCollectionCount, List<String> abnormalCategories,
            ProjectForecastRowView forecast) {
    }

    static List<ProjectFact> build(PeriodSpec spec, LocalDate asOf,
            SettleReconcileSource.Snapshot snap, List<ReconcileLedgerRowView> ledgerRows,
            Map<String, ProjectForecastRowView> forecasts, Map<Long, Set<String>> expenseCashMonths,
            Map<Long, SettleOperatingExpenseQuery.ProjectCash> cashByProject,
            SupplierFacts supplierFacts, Filters filters, Set<String> visibleProjects) {
        Map<String, Acc> accs = new LinkedHashMap<>();
        collectLedger(ledgerRows, accs, visibleProjects);
        collectCashProjects(snap, expenseCashMonths, supplierFacts, accs, filters, visibleProjects);
        List<ProjectFact> out = new ArrayList<>();
        for (Acc acc : accs.values()) {
            ProjectFact fact = SettleOperatingFactSupport.factOf(spec, asOf, snap, acc, forecasts,
                    cashByProject, filters);
            if (fact != null) {
                out.add(fact);
            }
        }
        out.sort((a, b) -> a.proj().compareTo(b.proj()));
        return out;
    }

    private static void collectLedger(List<ReconcileLedgerRowView> rows, Map<String, Acc> accs,
            Set<String> visible) {
        for (ReconcileLedgerRowView row : rows) {
            String proj = OaTexts.text(row.proj());
            if (proj.isEmpty() || visible != null && !visible.contains(proj)) {
                continue;
            }
            accs.computeIfAbsent(proj, Acc::new).slices()
                    .add(SettleOperatingFactSupport.sliceOf(row));
        }
    }

    private static void collectCashProjects(SettleReconcileSource.Snapshot snap,
            Map<Long, Set<String>> expenseCashMonths, SupplierFacts supplierFacts,
            Map<String, Acc> accs, Filters filters, Set<String> visible) {
        Map<String, Set<String>> byCode = new LinkedHashMap<>();
        for (Map.Entry<Long, Set<String>> entry : expenseCashMonths.entrySet()) {
            LedgerProjectRef p = snap.projectById.get(entry.getKey());
            if (p != null && OaTexts.hasText(p.pcode())) {
                addCashMonths(byCode, p.pcode(), entry.getValue());
            }
        }
        for (Map.Entry<String, Set<String>> entry : supplierFacts.cashMonthsByProject().entrySet()) {
            addCashMonths(byCode, entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, Set<String>> entry : byCode.entrySet()) {
            if (includeCashProject(entry.getKey(), visible, filters, supplierFacts)) {
                accs.computeIfAbsent(entry.getKey(), Acc::new).cashMonths()
                        .addAll(entry.getValue());
            }
        }
    }

    private static boolean includeCashProject(String proj, Set<String> visible, Filters filters,
            SupplierFacts supplierFacts) {
        boolean visibleOk = visible == null || visible.contains(proj);
        boolean supplierOk = filters.supplier().isEmpty()
                || supplierFacts.projectsTouched().contains(proj);
        return visibleOk && supplierOk;
    }

    private static void addCashMonths(Map<String, Set<String>> byCode, String proj,
            Set<String> months) {
        if (!OaTexts.hasText(proj) || months == null || months.isEmpty()) {
            return;
        }
        byCode.computeIfAbsent(proj, k -> new LinkedHashSet<>()).addAll(months);
    }
}
