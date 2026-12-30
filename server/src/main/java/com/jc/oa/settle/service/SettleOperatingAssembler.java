package com.jc.oa.settle.service;

import com.jc.oa.accounting.dto.ProjectForecastRowView;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.dto.OperatingForecastView;
import com.jc.oa.settle.dto.OperatingMetricsView;
import com.jc.oa.settle.dto.OperatingProjectRowView;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.ProjectFact;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/** 经营总览/汇总纯映射 (ticket 08): 金额十进制字符串保留 null (未知/缺失不用零补齐); 全期预估标识明确. */
final class SettleOperatingAssembler {

    private SettleOperatingAssembler() {
    }

    static String money(BigDecimal value) {
        return value == null ? null : OaMoneyUtils.moneyText(value);
    }

    static OperatingProjectRowView projectRow(ProjectFact f) {
        SettleReconcileSupport.Metadata m = f.meta();
        return new OperatingProjectRowView(f.proj(), f.projectName(), m.customer(), m.customerName(),
                m.customerShort(), m.industry(), m.tags(), m.owner(), m.owners(), m.pm(),
                m.metadataSource(), m.needsVerify(), m.pendingVerify(), f.businessMonths(),
                SettleOperatingConstants.FORECAST_SCOPE_FULL,
                SettleOperatingConstants.FORECAST_LABEL_FULL,
                forecastView(f.forecast()), metricsView(f), f.overdueCount(), f.overdueDays(),
                f.pendingCollectionCount(), money(f.overdueAmount()), f.abnormalCategories());
    }

    static OperatingForecastView forecastView(ProjectForecastRowView f) {
        if (f == null) {
            return emptyForecast();
        }
        return new OperatingForecastView(SettleOperatingConstants.FORECAST_SCOPE_FULL,
                SettleOperatingConstants.FORECAST_LABEL_FULL,
                f.revenueOriginalKnown(), f.revenueOriginalAmount(),
                f.revenueConfirmedKnown(), f.revenueConfirmedAmount(),
                f.revenueRemainingKnown(), f.revenueRemainingAmount(),
                f.revenueLatestKnown(), f.revenueLatestAmount(),
                f.revenueDeviationKnown(), f.revenueDeviationAmount(),
                f.expenseOriginalKnown(), f.expenseOriginalAmount(),
                f.expenseConfirmedAmount(), f.supplierCostAmount(), f.otherExpenseAmount(),
                f.internalBaseCostAmount(),
                f.expenseRemainingKnown(), f.expenseRemainingAmount(),
                f.expenseLatestKnown(), f.expenseLatestAmount(),
                f.expenseDeviationKnown(), f.expenseDeviationAmount(),
                f.expectedBalanceKnown(), f.expectedBalanceAmount(),
                f.accountingState(), f.accountingStateText(), f.workEnded(), f.customerSettled(),
                f.settlementMissing(), f.missingSettlementMonths() == null ? List.of()
                        : f.missingSettlementMonths(),
                f.revenueConfirmed(), f.supplierCostConfirmed(), f.otherExpenseConfirmed(),
                f.expenseConfirmedComplete(), f.resultState(), f.resultStateText());
    }

    static OperatingForecastView emptyForecast() {
        return new OperatingForecastView(SettleOperatingConstants.FORECAST_SCOPE_FULL,
                SettleOperatingConstants.FORECAST_LABEL_FULL, false, null, false, null, false, null,
                false, null, false, null, false, null, null, null, null, null, false, null,
                false, null, false, null, false, null, "", "", false, false, false, List.of(),
                false, false, false, false, "", "");
    }

    static OperatingMetricsView metricsView(ProjectFact f) {
        return new OperatingMetricsView(f.customerSettled(), f.settlementMissing(),
                money(f.projectReceivable()), money(f.ourInvoiced()), money(f.customerReceived()),
                money(f.supplierPayable()), money(f.pendingTotal()), money(f.supplierPaid()),
                money(f.otherPayable()), money(f.projectPayable()), money(f.internalBaseCost()),
                money(f.dualDiff()),
                money(f.projectBalance()), money(f.expenseCashPaid()), money(f.reimCashPaid()),
                money(f.customerUnreceived()), money(f.projectUnsettled()));
    }

    private record ForecastAmounts(String revOrig, String revConf, String revRem, String revLat,
            String revDev, String expOrig, String expRem, String expLat, String expDev, String expBal) {
        static ForecastAmounts of(List<ProjectForecastRowView> fs) {
            String revOrig = sumIfAllKnown(fs, ProjectForecastRowView::revenueOriginalKnown,
                    ProjectForecastRowView::revenueOriginalAmount);
            String revConf = sumIfAllKnown(fs, ProjectForecastRowView::revenueConfirmedKnown,
                    ProjectForecastRowView::revenueConfirmedAmount);
            String revRem = sumIfAllKnown(fs, ProjectForecastRowView::revenueRemainingKnown,
                    ProjectForecastRowView::revenueRemainingAmount);
            String revLat = sumIfAllKnown(fs, ProjectForecastRowView::revenueLatestKnown,
                    ProjectForecastRowView::revenueLatestAmount);
            String revDev = sumIfAllKnown(fs, ProjectForecastRowView::revenueDeviationKnown,
                    ProjectForecastRowView::revenueDeviationAmount);
            String expOrig = sumIfAllKnown(fs, ProjectForecastRowView::expenseOriginalKnown,
                    ProjectForecastRowView::expenseOriginalAmount);
            String expRem = sumIfAllKnown(fs, ProjectForecastRowView::expenseRemainingKnown,
                    ProjectForecastRowView::expenseRemainingAmount);
            String expLat = sumIfAllKnown(fs, ProjectForecastRowView::expenseLatestKnown,
                    ProjectForecastRowView::expenseLatestAmount);
            String expDev = sumIfAllKnown(fs, ProjectForecastRowView::expenseDeviationKnown,
                    ProjectForecastRowView::expenseDeviationAmount);
            String expBal = sumIfAllKnown(fs, ProjectForecastRowView::expectedBalanceKnown,
                    ProjectForecastRowView::expectedBalanceAmount);
            return new ForecastAmounts(revOrig, revConf, revRem, revLat, revDev,
                    expOrig, expRem, expLat, expDev, expBal);
        }
    }

    static OperatingForecastView summaryForecast(List<ProjectFact> facts) {
        List<ProjectForecastRowView> fs = forecastRows(facts);
        if (fs.isEmpty()) {
            return emptyForecast();
        }
        ForecastAmounts a = ForecastAmounts.of(fs);
        return new OperatingForecastView(SettleOperatingConstants.FORECAST_SCOPE_FULL,
                SettleOperatingConstants.FORECAST_LABEL_FULL,
                a.revOrig() != null, a.revOrig(), a.revConf() != null, a.revConf(),
                a.revRem() != null, a.revRem(), a.revLat() != null, a.revLat(),
                a.revDev() != null, a.revDev(), a.expOrig() != null, a.expOrig(),
                sumStrings(fs, ProjectForecastRowView::expenseConfirmedAmount),
                sumStrings(fs, ProjectForecastRowView::supplierCostAmount),
                sumStrings(fs, ProjectForecastRowView::otherExpenseAmount),
                sumStrings(fs, ProjectForecastRowView::internalBaseCostAmount),
                a.expRem() != null, a.expRem(), a.expLat() != null, a.expLat(),
                a.expDev() != null, a.expDev(), a.expBal() != null, a.expBal(), "", "",
                fs.stream().anyMatch(ProjectForecastRowView::workEnded),
                fs.stream().anyMatch(ProjectForecastRowView::customerSettled),
                fs.stream().anyMatch(ProjectForecastRowView::settlementMissing),
                missingMonths(fs),
                fs.stream().anyMatch(ProjectForecastRowView::revenueConfirmed),
                fs.stream().anyMatch(ProjectForecastRowView::supplierCostConfirmed),
                fs.stream().anyMatch(ProjectForecastRowView::otherExpenseConfirmed),
                fs.stream().allMatch(ProjectForecastRowView::expenseConfirmedComplete), "", "");
    }

    private static boolean allKnown(List<ProjectForecastRowView> fs,
            Function<ProjectForecastRowView, Boolean> known) {
        return !fs.isEmpty() && fs.stream().allMatch(known::apply);
    }

    private static String sumIfAllKnown(List<ProjectForecastRowView> fs,
            Function<ProjectForecastRowView, Boolean> known,
            Function<ProjectForecastRowView, String> amount) {
        return allKnown(fs, known) ? sumStrings(fs, amount) : null;
    }

    private static List<ProjectForecastRowView> forecastRows(List<ProjectFact> facts) {
        List<ProjectForecastRowView> out = new ArrayList<>();
        for (ProjectFact f : facts) {
            if (f.forecast() != null) {
                out.add(f.forecast());
            }
        }
        return out;
    }

    private static List<String> missingMonths(List<ProjectForecastRowView> fs) {
        Set<String> missing = new LinkedHashSet<>();
        for (ProjectForecastRowView f : fs) {
            if (f.missingSettlementMonths() != null) {
                missing.addAll(f.missingSettlementMonths());
            }
        }
        List<String> sorted = new ArrayList<>(missing);
        sorted.sort(String::compareTo);
        return sorted;
    }

    static OperatingMetricsView summaryMetrics(List<ProjectFact> facts) {
        return new OperatingMetricsView(facts.stream().anyMatch(ProjectFact::customerSettled),
                facts.stream().anyMatch(ProjectFact::settlementMissing),
                nullableSum(facts, ProjectFact::projectReceivable),
                nullableSum(facts, ProjectFact::ourInvoiced),
                nullableSum(facts, ProjectFact::customerReceived),
                moneyZeroSum(facts, ProjectFact::supplierPayable),
                moneyZeroSum(facts, ProjectFact::pendingTotal),
                moneyZeroSum(facts, ProjectFact::supplierPaid),
                moneyZeroSum(facts, ProjectFact::otherPayable),
                moneyZeroSum(facts, ProjectFact::projectPayable),
                moneyZeroSum(facts, ProjectFact::internalBaseCost),
                nullableSum(facts, ProjectFact::dualDiff),
                nullableSum(facts, ProjectFact::projectBalance),
                moneyZeroSum(facts, ProjectFact::expenseCashPaid),
                moneyZeroSum(facts, ProjectFact::reimCashPaid),
                nullableSum(facts, ProjectFact::customerUnreceived),
                moneyZeroSum(facts, ProjectFact::projectUnsettled));
    }

    private static String sumStrings(List<ProjectForecastRowView> rows,
            Function<ProjectForecastRowView, String> getter) {
        BigDecimal total = null;
        for (ProjectForecastRowView row : rows) {
            BigDecimal value = OaTexts.num(getter.apply(row));
            if (value != null) {
                total = (total == null ? BigDecimal.ZERO : total).add(value);
            }
        }
        return money(total);
    }

    private static String nullableSum(List<ProjectFact> facts, Function<ProjectFact, BigDecimal> getter) {
        BigDecimal total = null;
        for (ProjectFact f : facts) {
            BigDecimal value = getter.apply(f);
            if (value != null) {
                total = (total == null ? BigDecimal.ZERO : total).add(value);
            }
        }
        return money(total);
    }

    private static String moneyZeroSum(List<ProjectFact> facts, Function<ProjectFact, BigDecimal> getter) {
        BigDecimal total = BigDecimal.ZERO;
        for (ProjectFact f : facts) {
            total = total.add(OaTexts.nvl(getter.apply(f)));
        }
        return money(OaMoneyUtils.cents(total));
    }
}
