package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.dto.OperatingAnalysisMetricsView;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.MonthSlice;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.ProjectFact;
import com.jc.oa.settle.service.SettleOperatingSupplierSupport.SupplierRow;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 多维经营分析指标累加器 (ticket 08): 发生额按期间/业务发生月累加, 缺失客户侧金额保持 null;
 * 全期预估只由本期段承载 (prev/yearAgo 段不填预估), 避免逐月/逐期重复叠加;
 * 异常四类与供应商三口径字段独立, 互不替代.
 */
final class SettleOperatingMetricsSupport {

    static final Set<String> SORT_METRICS = Set.of("projectReceivable", "projectBalance",
            "supplierPayable", "supplierPaid", "supplierPaidCash", "supplierActualUnpaid",
            "projectUnsettled", "customerReceived", "customerUnreceived", "expenseAmount",
            "expenseCashPaid", "overdueAmount", "internalBaseCost", "dimKey");

    private SettleOperatingMetricsSupport() {
    }

    static final class MetricsAcc {
        private boolean customerSettled;
        private boolean settlementMissing;
        private boolean loss;
        private boolean costOverForecast;
        private boolean overdueCollection;
        private int overdueCount;
        private int overdueDays;
        private int pendingCollectionCount;
        private BigDecimal revenueLatestAmount;
        private BigDecimal revenueDeviationAmount;
        private BigDecimal expenseLatestAmount;
        private BigDecimal expenseDeviationAmount;
        private BigDecimal expectedBalanceAmount;
        private BigDecimal projectReceivable;
        private BigDecimal ourInvoiced;
        private BigDecimal customerReceived;
        private BigDecimal supplierPayable;
        private BigDecimal pendingTotal;
        private BigDecimal supplierPaid;
        private BigDecimal supplierPaidCash;
        private BigDecimal otherPayable;
        private BigDecimal projectPayable;
        private BigDecimal internalBaseCost;
        private BigDecimal dualDiff;
        private BigDecimal projectBalance;
        private BigDecimal expenseCashPaid;
        private BigDecimal reimCashPaid;
        private BigDecimal expenseAmount;
        private BigDecimal customerUnreceived;
        private BigDecimal projectUnsettled;
        private BigDecimal supplierActualUnpaid;
        private BigDecimal overdueAmount;

        static MetricsAcc fromFact(ProjectFact f, boolean includeForecast) {
            MetricsAcc acc = new MetricsAcc();
            acc.projectReceivable = f.projectReceivable();
            acc.ourInvoiced = f.ourInvoiced();
            acc.customerReceived = f.customerReceived();
            acc.supplierPayable = f.supplierPayable();
            acc.pendingTotal = f.pendingTotal();
            acc.supplierPaid = f.supplierPaid();
            acc.otherPayable = f.otherPayable();
            acc.projectPayable = f.projectPayable();
            acc.internalBaseCost = f.internalBaseCost();
            acc.dualDiff = f.dualDiff();
            acc.projectBalance = f.projectBalance();
            acc.addFactExtras(f, includeForecast);
            return acc;
        }

        static MetricsAcc fromSupplier(SupplierRow row) {
            MetricsAcc acc = new MetricsAcc();
            acc.supplierPayable = row.settledPayable();
            acc.pendingTotal = row.pendingTotal();
            acc.supplierPaid = row.paidProject();
            acc.supplierPaidCash = row.paidCash();
            acc.supplierActualUnpaid = row.actualUnpaid();
            return acc;
        }

        static MetricsAcc fromExpense(BigDecimal amount, BigDecimal cash) {
            MetricsAcc acc = new MetricsAcc();
            acc.expenseAmount = amount;
            acc.expenseCashPaid = cash;
            return acc;
        }

        static MetricsAcc fromInternalBase(BigDecimal amount) {
            MetricsAcc acc = new MetricsAcc();
            acc.internalBaseCost = amount;
            return acc;
        }

        void addSliceFlow(MonthSlice slice) {
            customerSettled |= slice.customerSettled();
            settlementMissing |= !slice.customerSettled()
                    && (positive(slice.supplierPayable()) || positive(slice.otherPayable())
                            || positive(slice.internalBaseCost()));
            projectReceivable = addNullable(projectReceivable, slice.projectReceivable());
            dualDiff = addNullable(dualDiff, slice.dualDiff());
            projectBalance = addNullable(projectBalance, slice.projectBalance());
            ourInvoiced = addSum(ourInvoiced, slice.ourInvoiced());
            customerReceived = addSum(customerReceived, slice.customerReceived());
            supplierPayable = addSum(supplierPayable, slice.supplierPayable());
            pendingTotal = addSum(pendingTotal, slice.pendingTotal());
            supplierPaid = addSum(supplierPaid, slice.supplierPaid());
            otherPayable = addSum(otherPayable, slice.otherPayable());
            projectPayable = addSum(projectPayable, slice.projectPayable());
            internalBaseCost = addSum(internalBaseCost, slice.internalBaseCost());
        }

        void addFactExtras(ProjectFact f, boolean includeForecast) {
            customerSettled |= f.customerSettled();
            settlementMissing |= f.settlementMissing();
            loss |= f.loss();
            costOverForecast |= f.costOverForecast();
            overdueCollection |= f.overdueCollection();
            overdueCount += f.overdueCount();
            overdueDays = Math.max(overdueDays, f.overdueDays());
            pendingCollectionCount += f.pendingCollectionCount();
            overdueAmount = addSum(overdueAmount, f.overdueAmount());
            expenseCashPaid = addSum(expenseCashPaid, f.expenseCashPaid());
            reimCashPaid = addSum(reimCashPaid, f.reimCashPaid());
            customerUnreceived = addNullable(customerUnreceived, f.customerUnreceived());
            projectUnsettled = addSum(projectUnsettled, f.projectUnsettled());
            if (includeForecast && f.forecast() != null) {
                revenueLatestAmount = addNullable(revenueLatestAmount,
                        OaTexts.num(f.forecast().revenueLatestAmount()));
                revenueDeviationAmount = addNullable(revenueDeviationAmount,
                        OaTexts.num(f.forecast().revenueDeviationAmount()));
                expenseLatestAmount = addNullable(expenseLatestAmount,
                        OaTexts.num(f.forecast().expenseLatestAmount()));
                expenseDeviationAmount = addNullable(expenseDeviationAmount,
                        OaTexts.num(f.forecast().expenseDeviationAmount()));
                expectedBalanceAmount = addNullable(expectedBalanceAmount,
                        OaTexts.num(f.forecast().expectedBalanceAmount()));
            }
        }

        OperatingAnalysisMetricsView view() {
            return new OperatingAnalysisMetricsView(customerSettled, settlementMissing, loss,
                    costOverForecast, overdueCollection, overdueCount, overdueDays,
                    pendingCollectionCount,
                    SettleOperatingAssembler.money(revenueLatestAmount),
                    SettleOperatingAssembler.money(revenueDeviationAmount),
                    SettleOperatingAssembler.money(expenseLatestAmount),
                    SettleOperatingAssembler.money(expenseDeviationAmount),
                    SettleOperatingAssembler.money(expectedBalanceAmount),
                    SettleOperatingAssembler.money(projectReceivable),
                    SettleOperatingAssembler.money(ourInvoiced),
                    SettleOperatingAssembler.money(customerReceived),
                    SettleOperatingAssembler.money(supplierPayable),
                    SettleOperatingAssembler.money(pendingTotal),
                    SettleOperatingAssembler.money(supplierPaid),
                    SettleOperatingAssembler.money(supplierPaidCash),
                    SettleOperatingAssembler.money(otherPayable),
                    SettleOperatingAssembler.money(projectPayable),
                    SettleOperatingAssembler.money(internalBaseCost),
                    SettleOperatingAssembler.money(dualDiff),
                    SettleOperatingAssembler.money(projectBalance),
                    SettleOperatingAssembler.money(expenseCashPaid),
                    SettleOperatingAssembler.money(reimCashPaid),
                    SettleOperatingAssembler.money(expenseAmount),
                    SettleOperatingAssembler.money(customerUnreceived),
                    SettleOperatingAssembler.money(projectUnsettled),
                    SettleOperatingAssembler.money(supplierActualUnpaid),
                    SettleOperatingAssembler.money(overdueAmount));
        }

        private static boolean positive(BigDecimal value) {
            return value != null && value.signum() > 0;
        }

        private static BigDecimal addNullable(BigDecimal acc, BigDecimal value) {
            if (value == null) {
                return acc;
            }
            return acc == null ? value : acc.add(value);
        }

        private static BigDecimal addSum(BigDecimal acc, BigDecimal value) {
            if (value == null) {
                return acc;
            }
            return OaTexts.nvl(acc).add(value);
        }
    }

    static OperatingAnalysisMetricsView empty() {
        return new MetricsAcc().view();
    }

    static boolean allowedMetric(String metric) {
        return SORT_METRICS.contains(metric);
    }

    private static final Map<String, Function<OperatingAnalysisMetricsView, String>> METRIC_GETTERS =
            Map.ofEntries(
                    Map.entry("projectReceivable", OperatingAnalysisMetricsView::projectReceivable),
                    Map.entry("projectBalance", OperatingAnalysisMetricsView::projectBalance),
                    Map.entry("supplierPayable", OperatingAnalysisMetricsView::supplierPayable),
                    Map.entry("supplierPaid", OperatingAnalysisMetricsView::supplierPaid),
                    Map.entry("supplierPaidCash", OperatingAnalysisMetricsView::supplierPaidCash),
                    Map.entry("supplierActualUnpaid",
                            OperatingAnalysisMetricsView::supplierActualUnpaid),
                    Map.entry("projectUnsettled", OperatingAnalysisMetricsView::projectUnsettled),
                    Map.entry("customerReceived", OperatingAnalysisMetricsView::customerReceived),
                    Map.entry("customerUnreceived", OperatingAnalysisMetricsView::customerUnreceived),
                    Map.entry("expenseAmount", OperatingAnalysisMetricsView::expenseAmount),
                    Map.entry("expenseCashPaid", OperatingAnalysisMetricsView::expenseCashPaid),
                    Map.entry("overdueAmount", OperatingAnalysisMetricsView::overdueAmount),
                    Map.entry("internalBaseCost", OperatingAnalysisMetricsView::internalBaseCost));

    /** 按指标字段取值 (null 排最后); 未知字段回 null */
    static BigDecimal metricValue(OperatingAnalysisMetricsView m, String metric) {
        Function<OperatingAnalysisMetricsView, String> getter = METRIC_GETTERS.get(metric);
        return getter == null ? null : OaTexts.num(getter.apply(m));
    }

    static List<String> sortableMetrics() {
        return SORT_METRICS.stream().sorted().toList();
    }
}
