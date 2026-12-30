package com.jc.oa.settle.service.support;

import com.jc.oa.settle.dto.OperatingAnalysisMetricsView;
import com.jc.oa.settle.dto.OperatingAnalysisRowView;
import com.jc.oa.settle.dto.OperatingForecastView;
import com.jc.oa.settle.dto.OperatingMetricsView;
import com.jc.oa.settle.dto.OperatingProjectRowView;
import com.jc.oa.settle.dto.OperatingSummaryView;
import com.jc.oa.settle.service.support.SettleReconcileExportXlsxSupport.SheetData;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * 经营看板导出多页表装配 (ticket 09): 汇总 + 当前视图明细两页;
 * hiddenColumns 命中的字段整列/整行不写入 (表头与数据都不含), 金额保持分精度数值格.
 */
public final class SettleOperatingExportSheetSupport {

    private SettleOperatingExportSheetSupport() {
    }

    private record Col<T>(String field, String title, Function<T, Object> get, boolean money) {
    }

    private record RowDef(String field, String title, String value) {
    }

    private record MetricDef(String field, String title,
            Function<OperatingAnalysisMetricsView, String> get) {
    }

    private static final List<MetricDef> METRICS = List.of(
            m("projectReceivable", "项目应收", OperatingAnalysisMetricsView::projectReceivable),
            m("projectBalance", "项目结余", OperatingAnalysisMetricsView::projectBalance),
            m("supplierPayable", "供应商应付", OperatingAnalysisMetricsView::supplierPayable),
            m("supplierPaid", "供应商实付(项目口径)", OperatingAnalysisMetricsView::supplierPaid),
            m("supplierPaidCash", "供应商逐笔实付", OperatingAnalysisMetricsView::supplierPaidCash),
            m("supplierActualUnpaid", "供应商实际未付余额",
                    OperatingAnalysisMetricsView::supplierActualUnpaid),
            m("projectUnsettled", "项目未付清结算金额",
                    OperatingAnalysisMetricsView::projectUnsettled),
            m("customerReceived", "客户回款", OperatingAnalysisMetricsView::customerReceived),
            m("customerUnreceived", "客户未回款", OperatingAnalysisMetricsView::customerUnreceived),
            m("expenseAmount", "费用成本", OperatingAnalysisMetricsView::expenseAmount),
            m("expenseCashPaid", "费用现金支出", OperatingAnalysisMetricsView::expenseCashPaid),
            m("overdueAmount", "逾期金额", OperatingAnalysisMetricsView::overdueAmount),
            m("internalBaseCost", "内部基地成本", OperatingAnalysisMetricsView::internalBaseCost),
            m("revenueLatestAmount", "收入最新预计",
                    OperatingAnalysisMetricsView::revenueLatestAmount),
            m("expectedBalanceAmount", "预计结余",
                    OperatingAnalysisMetricsView::expectedBalanceAmount),
            m("expenseLatestAmount", "支出最新预计",
                    OperatingAnalysisMetricsView::expenseLatestAmount));

    private static MetricDef m(String field, String title,
            Function<OperatingAnalysisMetricsView, String> get) {
        return new MetricDef(field, title, get);
    }

    public static List<SheetData> build(OperatingSummaryView summary,
            List<OperatingProjectRowView> overviewRows, List<OperatingAnalysisRowView> analysisRows,
            Set<String> summaryHidden, Set<String> detailHidden, boolean analysisMode) {
        List<SheetData> sheets = new ArrayList<>();
        sheets.add(summarySheet(summary, summaryHidden));
        sheets.add(analysisMode ? analysisSheet(analysisRows, detailHidden)
                : overviewSheet(overviewRows, detailHidden));
        return sheets;
    }

    private static SheetData summarySheet(OperatingSummaryView s, Set<String> hidden) {
        List<String> headers = List.of("项目", "值");
        List<List<Object>> rows = new ArrayList<>();
        if (s == null) {
            return new SheetData("汇总", headers, rows);
        }
        rows.add(Arrays.asList("期间", s.from() + " ~ " + s.to()));
        rows.add(Arrays.asList("项目数", s.projectCount()));
        List<RowDef> defs = new ArrayList<>();
        defs.addAll(forecastDefs(s.forecast()));
        defs.addAll(periodDefs(s.period()));
        defs.addAll(summaryDefs(s));
        for (RowDef d : defs) {
            if (!hidden.contains(d.field())) {
                rows.add(Arrays.asList(d.title(), moneyCell(d.value())));
            }
        }
        return new SheetData("汇总", headers, rows);
    }

    private static List<RowDef> forecastDefs(OperatingForecastView f) {
        if (f == null) {
            return List.of();
        }
        return List.of(
                new RowDef("revenueOriginalAmount", "收入原预计", f.revenueOriginalAmount()),
                new RowDef("revenueConfirmedAmount", "收入已确认", f.revenueConfirmedAmount()),
                new RowDef("revenueRemainingAmount", "收入剩余预估", f.revenueRemainingAmount()),
                new RowDef("revenueLatestAmount", "收入最新预计", f.revenueLatestAmount()),
                new RowDef("revenueDeviationAmount", "收入偏差", f.revenueDeviationAmount()),
                new RowDef("expectedBalanceAmount", "预计结余", f.expectedBalanceAmount()),
                new RowDef("expenseOriginalAmount", "支出原预计", f.expenseOriginalAmount()),
                new RowDef("expenseConfirmedAmount", "支出已确认", f.expenseConfirmedAmount()),
                new RowDef("internalBaseCostAmount", "内部基地成本(全期)", f.internalBaseCostAmount()),
                new RowDef("expenseRemainingAmount", "支出剩余预估", f.expenseRemainingAmount()),
                new RowDef("expenseLatestAmount", "支出最新预计", f.expenseLatestAmount()),
                new RowDef("expenseDeviationAmount", "支出偏差", f.expenseDeviationAmount()));
    }

    private static List<RowDef> periodDefs(OperatingMetricsView m) {
        if (m == null) {
            return List.of();
        }
        return List.of(
                new RowDef("projectReceivable", "项目应收", m.projectReceivable()),
                new RowDef("ourInvoiced", "我方开票", m.ourInvoiced()),
                new RowDef("customerReceived", "客户回款", m.customerReceived()),
                new RowDef("supplierPayable", "供应商应付", m.supplierPayable()),
                new RowDef("pendingTotal", "待结算金额", m.pendingTotal()),
                new RowDef("supplierPaid", "供应商实付(项目口径)", m.supplierPaid()),
                new RowDef("otherPayable", "其他应付", m.otherPayable()),
                new RowDef("projectPayable", "项目应付", m.projectPayable()),
                new RowDef("internalBaseCost", "内部基地成本", m.internalBaseCost()),
                new RowDef("dualDiff", "双侧结算差额", m.dualDiff()),
                new RowDef("projectBalance", "项目结余", m.projectBalance()),
                new RowDef("expenseCashPaid", "费用现金支出", m.expenseCashPaid()),
                new RowDef("reimCashPaid", "报销现金支出", m.reimCashPaid()),
                new RowDef("customerUnreceived", "客户未回款", m.customerUnreceived()),
                new RowDef("projectUnsettled", "项目未付清结算金额", m.projectUnsettled()));
    }

    private static List<RowDef> summaryDefs(OperatingSummaryView s) {
        return List.of(
                new RowDef("supplierPaidCash", "供应商逐笔实付", s.supplierPaidCash()),
                new RowDef("supplierActualUnpaid", "供应商实际未付余额", s.supplierActualUnpaid()),
                new RowDef("pendingExpenseAmount", "待归属费用", s.pendingExpenseAmount()),
                new RowDef("pendingExpenseCashPaid", "待归属费用现金", s.pendingExpenseCashPaid()),
                new RowDef("publicExpenseAmount", "公司公共费用", s.publicExpenseAmount()),
                new RowDef("publicExpenseCashPaid", "公司公共费用现金", s.publicExpenseCashPaid()),
                new RowDef("overdueAmount", "逾期金额", s.overdueAmount()));
    }

    private static SheetData overviewSheet(List<OperatingProjectRowView> rows, Set<String> hidden) {
        return sheet("项目明细", overviewDefs(), rows == null ? List.of() : rows, hidden);
    }

    private static List<Col<OperatingProjectRowView>> overviewDefs() {
        List<Col<OperatingProjectRowView>> cols = new ArrayList<>(overviewTextDefs());
        cols.addAll(overviewMoneyDefs());
        cols.add(col(null, "异常类别", r -> String.join(",", r.abnormalCategories() == null
                ? List.of() : r.abnormalCategories())));
        return cols;
    }

    private static List<Col<OperatingProjectRowView>> overviewTextDefs() {
        return List.of(
                col(null, "项目编号", OperatingProjectRowView::proj),
                col(null, "项目名称", OperatingProjectRowView::projectName),
                col("customerShort", "客户简称", OperatingProjectRowView::customerShort),
                col(null, "行业", OperatingProjectRowView::industry),
                col(null, "负责人", OperatingProjectRowView::owner),
                col(null, "业务月份", r -> String.join(",", r.businessMonths() == null
                        ? List.of() : r.businessMonths())),
                col(null, "经营核算状态", r -> forecast(r,
                        OperatingForecastView::accountingStateText)));
    }

    private static List<Col<OperatingProjectRowView>> overviewMoneyDefs() {
        return List.of(
                mcol("revenueLatestAmount", "收入最新预计", r -> forecast(r,
                        OperatingForecastView::revenueLatestAmount)),
                mcol("expectedBalanceAmount", "预计结余", r -> forecast(r,
                        OperatingForecastView::expectedBalanceAmount)),
                mcol("projectReceivable", "项目应收", r -> metric(r,
                        OperatingMetricsView::projectReceivable)),
                mcol("customerReceived", "客户回款", r -> metric(r,
                        OperatingMetricsView::customerReceived)),
                mcol("supplierPayable", "供应商应付", r -> metric(r,
                        OperatingMetricsView::supplierPayable)),
                mcol("supplierPaid", "供应商实付(项目口径)", r -> metric(r,
                        OperatingMetricsView::supplierPaid)),
                mcol("otherPayable", "其他应付", r -> metric(r, OperatingMetricsView::otherPayable)),
                mcol("projectPayable", "项目应付", r -> metric(r,
                        OperatingMetricsView::projectPayable)),
                mcol("internalBaseCost", "内部基地成本", r -> metric(r,
                        OperatingMetricsView::internalBaseCost)),
                mcol("dualDiff", "双侧结算差额", r -> metric(r, OperatingMetricsView::dualDiff)),
                mcol("projectBalance", "项目结余", r -> metric(r,
                        OperatingMetricsView::projectBalance)),
                mcol("projectUnsettled", "项目未付清结算金额", r -> metric(r,
                        OperatingMetricsView::projectUnsettled)),
                mcol("expenseCashPaid", "费用现金支出", r -> metric(r,
                        OperatingMetricsView::expenseCashPaid)),
                mcol("reimCashPaid", "报销现金支出", r -> metric(r,
                        OperatingMetricsView::reimCashPaid)),
                mcol("customerUnreceived", "客户未回款", r -> metric(r,
                        OperatingMetricsView::customerUnreceived)),
                mcol("overdueAmount", "逾期金额", OperatingProjectRowView::overdueAmount));
    }

    private static SheetData analysisSheet(List<OperatingAnalysisRowView> rows, Set<String> hidden) {
        return sheet("明细", analysisDefs(), rows == null ? List.of() : rows, hidden);
    }

    private static List<Col<OperatingAnalysisRowView>> analysisDefs() {
        List<Col<OperatingAnalysisRowView>> cols = new ArrayList<>(List.of(
                col(null, "排名", OperatingAnalysisRowView::rank),
                col(null, "维度键", OperatingAnalysisRowView::dimKey),
                col(null, "维度名称", OperatingAnalysisRowView::dimLabel),
                col(null, "项目", OperatingAnalysisRowView::proj),
                col("customerShort", "客户简称", OperatingAnalysisRowView::customerShort),
                col(null, "行业", OperatingAnalysisRowView::industry),
                col(null, "负责人", OperatingAnalysisRowView::owner),
                col(null, "月份", OperatingAnalysisRowView::month),
                col(null, "异常类别", OperatingAnalysisRowView::abnormalCategoryText)));
        for (MetricDef d : METRICS) {
            String f = d.field();
            String t = d.title();
            cols.add(mcol(f, "本期" + t, r -> apply(r.current(), d.get())));
            cols.add(mcol(f, "环比" + t, r -> apply(r.previousPeriod(), d.get())));
            cols.add(mcol(f, "同比" + t, r -> apply(r.yearAgo(), d.get())));
        }
        return cols;
    }

    private static <T> Col<T> col(String field, String title, Function<T, Object> get) {
        return new Col<>(field, title, get, false);
    }

    private static <T> Col<T> mcol(String field, String title, Function<T, Object> get) {
        return new Col<>(field, title, get, true);
    }

    private static <T> SheetData sheet(String name, List<Col<T>> cols, List<T> rows,
            Set<String> hidden) {
        List<Col<T>> visible = cols.stream()
                .filter(c -> c.field() == null || !hidden.contains(c.field())).toList();
        List<String> headers = visible.stream().map(Col::title).toList();
        List<List<Object>> out = new ArrayList<>();
        for (T row : rows) {
            List<Object> cells = new ArrayList<>();
            for (Col<T> c : visible) {
                Object value = c.get().apply(row);
                cells.add(c.money() && value instanceof String str ? moneyCell(str) : value);
            }
            out.add(cells);
        }
        return new SheetData(name, headers, out);
    }

    private static String forecast(OperatingProjectRowView r,
            Function<OperatingForecastView, String> get) {
        return r.forecast() == null ? null : get.apply(r.forecast());
    }

    private static String metric(OperatingProjectRowView r,
            Function<OperatingMetricsView, String> get) {
        return r.period() == null ? null : get.apply(r.period());
    }

    private static String apply(OperatingAnalysisMetricsView m,
            Function<OperatingAnalysisMetricsView, String> get) {
        return m == null ? null : get.apply(m);
    }

    private static Object moneyCell(String value) {
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) { // swallow-ok: 非数字金额按原文文本导出, 不阻断导出
            return value;
        }
    }
}
