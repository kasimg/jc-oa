package com.jc.oa.settle.service;

import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.dto.ProjectForecastRowView;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.SettleReconcileConstants;
import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.ReceivableRef;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.Filters;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.MonthSlice;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.ProjectFact;
import com.jc.oa.settle.service.SettleOperatingExpenseQuery.ProjectCash;
import com.jc.oa.settle.service.SettleOperatingPeriodSupport.PeriodSpec;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 单项目经营事实派生 (ticket 08): 台账行切片/归属快照/期末余额/逾期与异常分类/全期预估接线。 */
final class SettleOperatingFactSupport {

    private SettleOperatingFactSupport() {
    }

    static final class Acc {
        private final String proj;
        private final List<MonthSlice> slices = new ArrayList<>();
        private final Set<String> cashMonths = new LinkedHashSet<>();

        Acc(String proj) {
            this.proj = proj;
        }

        String proj() {
            return proj;
        }

        List<MonthSlice> slices() {
            return slices;
        }

        Set<String> cashMonths() {
            return cashMonths;
        }
    }

    static MonthSlice sliceOf(ReconcileLedgerRowView row) {
        return new MonthSlice(OaTexts.text(row.month()), metaOf(row), num(row.projectReceivable()),
                num(row.ourInvoiced()), num(row.customerReceived()), num(row.supplierPayable()),
                num(row.pendingTotal()), num(row.supplierPaid()), num(row.otherPayable()),
                num(row.projectPayable()), num(row.internalBaseCost()), num(row.dualDiff()),
                num(row.projectBalance()), row.customerSettled());
    }

    static SettleReconcileSupport.Metadata metaOf(ReconcileLedgerRowView row) {
        return new SettleReconcileSupport.Metadata(row.projectName(), row.customer(), row.customerName(),
                row.customerShort(), row.industry(), row.tags() == null ? List.of() : row.tags(),
                row.owner(), row.owners() == null ? List.of() : row.owners(), row.pm(),
                row.metadataSource(), row.pendingVerify() == null ? List.of() : row.pendingVerify(),
                row.needsVerify());
    }

    static ProjectFact factOf(PeriodSpec spec, LocalDate asOf,
            SettleReconcileSource.Snapshot snap, Acc acc, Map<String, ProjectForecastRowView> forecasts,
            Map<Long, ProjectCash> cashByProject, Filters filters) {
        LedgerProjectRef project = snap.projectByCode.get(acc.proj());
        if (project == null) {
            return null;
        }
        acc.slices().sort((a, b) -> a.month().compareTo(b.month()));
        SettleReconcileSupport.Metadata meta = metaFor(snap, acc, spec);
        if (acc.slices().isEmpty()
                && !SettleReconcileSupport.matches(meta, acc.proj(), filters.ledgerFilters())) {
            return null;
        }
        ProjectCash cash = cashByProject.getOrDefault(project.pid(),
                new ProjectCash(BigDecimal.ZERO, BigDecimal.ZERO));
        Overdue overdue = overdueOf(snap, project.pid(), asOf);
        ProjectForecastRowView forecast = forecasts.get(acc.proj());
        boolean missing = missingSettlement(acc.slices(), forecast);
        List<String> abnormal = abnormalOf(forecast, overdue, missing);
        return new ProjectFact(acc.proj(), OaTexts.text(project.pname()), meta,
                List.copyOf(acc.slices()), businessMonths(acc),
                sumNullable(acc.slices(), MonthSlice::projectReceivable),
                sum(acc.slices(), MonthSlice::ourInvoiced),
                sum(acc.slices(), MonthSlice::customerReceived),
                sum(acc.slices(), MonthSlice::supplierPayable),
                sum(acc.slices(), MonthSlice::pendingTotal), sum(acc.slices(), MonthSlice::supplierPaid),
                sum(acc.slices(), MonthSlice::otherPayable),
                sum(acc.slices(), MonthSlice::projectPayable),
                sum(acc.slices(), MonthSlice::internalBaseCost),
                sumNullable(acc.slices(), MonthSlice::dualDiff),
                sumNullable(acc.slices(), MonthSlice::projectBalance),
                customerUnreceived(snap, project.pid(), spec.to()),
                SettleReconcilePayableSupport.unsettled(snap, project.pid(), spec.to(),
                        filters.payer(), supplierFilter(filters)).amount(),
                cash.expenseCash(), cash.reimCash(), overdue.amount(),
                acc.slices().stream().anyMatch(MonthSlice::customerSettled), missing,
                forecast == null ? List.of() : forecast.missingSettlementMonths(),
                forecast != null && ProjectAccountingConstants.RESULT_LOSS.equals(forecast.resultState()),
                costOverForecast(forecast), overdue.count() > 0, overdue.count(), overdue.days(),
                overdue.pendingCount(), abnormal, forecast);
    }

    private static List<String> businessMonths(Acc acc) {
        Set<String> months = new LinkedHashSet<>();
        for (MonthSlice slice : acc.slices()) {
            if (!slice.month().isEmpty()) {
                months.add(slice.month());
            }
        }
        months.addAll(acc.cashMonths());
        List<String> sorted = new ArrayList<>(months);
        sorted.sort(String::compareTo);
        return sorted;
    }

    private static SettleReconcileSupport.Metadata metaFor(SettleReconcileSource.Snapshot snap,
            Acc acc, PeriodSpec spec) {
        if (!acc.slices().isEmpty()) {
            MonthSlice latest = acc.slices().get(acc.slices().size() - 1);
            Set<String> pending = new LinkedHashSet<>();
            for (MonthSlice slice : acc.slices()) {
                pending.addAll(slice.meta().pendingVerify());
            }
            SettleReconcileSupport.Metadata m = latest.meta();
            return new SettleReconcileSupport.Metadata(m.projectName(), m.customer(), m.customerName(),
                    m.customerShort(), m.industry(), m.tags(), m.owner(), m.owners(), m.pm(),
                    m.metadataSource(), new ArrayList<>(pending), !pending.isEmpty());
        }
        String month = acc.cashMonths().isEmpty() ? spec.to()
                : acc.cashMonths().stream().max(String::compareTo).orElse(spec.to());
        return SettleReconcileSupport.metadata(snap, acc.proj(), month, List.of(), List.of());
    }

    private static BigDecimal customerUnreceived(SettleReconcileSource.Snapshot snap, Long pid,
            String endMonth) {
        BigDecimal receivable = receivableUpTo(snap, pid, endMonth);
        Receipts receipts = receiptsUpTo(snap, pid, endMonth);
        if (receivable != null) {
            return OaMoneyUtils.cents(receivable.subtract(receipts.total()));
        }
        return receipts.any() ? OaMoneyUtils.cents(receipts.total().negate()) : null;
    }

    private static BigDecimal receivableUpTo(SettleReconcileSource.Snapshot snap, Long pid,
            String endMonth) {
        BigDecimal receivable = null;
        for (SettleCustomerEntity head : snap.customerHeaders) {
            if (!pid.equals(head.getProjectId())) {
                continue;
            }
            String month = OaTexts.text(head.getPeriod());
            if (month.isEmpty() || month.compareTo(endMonth) <= 0) {
                receivable = (receivable == null ? BigDecimal.ZERO : receivable)
                        .add(OaTexts.nvl(head.getAmountTotal()));
            }
        }
        return receivable;
    }

    private record Receipts(BigDecimal total, boolean any) {
    }

    private static Receipts receiptsUpTo(SettleReconcileSource.Snapshot snap, Long pid,
            String endMonth) {
        BigDecimal received = BigDecimal.ZERO;
        boolean any = false;
        for (SettleReconcileSource.ReceiptFact fact : snap.receiptFacts) {
            if (!pid.equals(fact.projectId()) || fact.receivedOn() == null) {
                continue;
            }
            String month = SettleOperatingPeriodSupport.monthOf(fact.receivedOn());
            if (!month.isEmpty() && month.compareTo(endMonth) <= 0) {
                received = received.add(OaTexts.nvl(fact.amount()));
                any = true;
            }
        }
        return new Receipts(received, any);
    }

    record Overdue(int count, int days, int pendingCount, BigDecimal amount) {
    }

    private static Overdue overdueOf(SettleReconcileSource.Snapshot snap, Long pid, LocalDate asOf) {
        int count = 0;
        int days = 0;
        int pending = 0;
        BigDecimal amount = BigDecimal.ZERO;
        for (ReceivableRef r : snap.receivables) {
            if (!pid.equals(r.projectId()) || Integer.valueOf(SettleReconcileConstants.RECEIVABLE_PAID_STATUS)
                    .equals(r.status())) {
                continue;
            }
            if (r.dueOn() != null && asOf.isAfter(r.dueOn())) {
                count++;
                amount = amount.add(OaTexts.nvl(r.amount()));
                days = Math.max(days, (int) ChronoUnit.DAYS.between(r.dueOn(), asOf));
            } else {
                pending++;
            }
        }
        return new Overdue(count, days, pending, OaMoneyUtils.cents(amount));
    }

    private static boolean missingSettlement(List<MonthSlice> slices, ProjectForecastRowView forecast) {
        if (forecast != null && forecast.settlementMissing()) {
            return true;
        }
        for (MonthSlice slice : slices) {
            if (!slice.customerSettled() && (positive(slice.supplierPayable())
                    || positive(slice.otherPayable()) || positive(slice.internalBaseCost()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean positive(BigDecimal value) {
        return value != null && value.signum() > 0;
    }

    private static boolean costOverForecast(ProjectForecastRowView forecast) {
        if (forecast == null || !forecast.expenseDeviationKnown()) {
            return false;
        }
        BigDecimal dev = OaTexts.num(forecast.expenseDeviationAmount());
        return dev != null && dev.signum() > 0;
    }

    private static List<String> abnormalOf(ProjectForecastRowView forecast, Overdue overdue,
            boolean missing) {
        List<String> out = new ArrayList<>();
        if (forecast != null && ProjectAccountingConstants.RESULT_LOSS.equals(forecast.resultState())) {
            out.add(SettleOperatingConstants.ABNORMAL_LOSS);
        }
        if (costOverForecast(forecast)) {
            out.add(SettleOperatingConstants.ABNORMAL_COST_OVER);
        }
        if (overdue.count() > 0) {
            out.add(SettleOperatingConstants.ABNORMAL_OVERDUE);
        }
        if (missing) {
            out.add(SettleOperatingConstants.ABNORMAL_SETTLEMENT_MISSING);
        }
        return out;
    }

    private static Long supplierFilter(Filters filters) {
        return filters.supplier().isEmpty() ? null : SettlePayableSupport.supplierFilter(filters.supplier());
    }

    private static BigDecimal num(String value) {
        return OaTexts.num(value);
    }

    @FunctionalInterface
    private interface SliceField {
        BigDecimal get(MonthSlice slice);
    }

    private static BigDecimal sum(List<MonthSlice> slices, SliceField field) {
        BigDecimal total = BigDecimal.ZERO;
        for (MonthSlice slice : slices) {
            total = total.add(OaTexts.nvl(field.get(slice)));
        }
        return OaMoneyUtils.cents(total);
    }

    private static BigDecimal sumNullable(List<MonthSlice> slices, SliceField field) {
        BigDecimal total = null;
        for (MonthSlice slice : slices) {
            BigDecimal value = field.get(slice);
            if (value != null) {
                total = (total == null ? BigDecimal.ZERO : total).add(value);
            }
        }
        return total == null ? null : OaMoneyUtils.cents(total);
    }
}
