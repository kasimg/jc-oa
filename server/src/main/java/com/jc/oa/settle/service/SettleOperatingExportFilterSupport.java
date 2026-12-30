package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.TableMemoryFilterSupport;
import com.jc.oa.common.web.tablefilter.TableMemoryFilterSupport.ColumnAccessor;
import com.jc.oa.settle.dto.OperatingAnalysisMetricsView;
import com.jc.oa.settle.dto.OperatingAnalysisRowView;
import com.jc.oa.settle.dto.OperatingExportRequest;
import com.jc.oa.settle.dto.OperatingForecastView;
import com.jc.oa.settle.dto.OperatingMetricsView;
import com.jc.oa.settle.dto.OperatingProjectRowView;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 经营看板导出内存表头筛选与排序适配器 (覆盖总览 Overview 与多维分析 Analysis)。
 */
final class SettleOperatingExportFilterSupport {

    private static final String COL_CUSTOMER_SHORT = "customerShort";
    private static final String COL_INDUSTRY = "industry";
    private static final String COL_OWNER = "owner";
    private static final String COL_PROJ_NAME = "projectName";
    private static final String COL_BIZ_MONTHS = "businessMonths";
    private static final String COL_ACCOUNTING_STATE = "accountingState";
    private static final String COL_ABNORMAL_CATS = "abnormalCategories";
    private static final String COL_RANK = "rank";
    private static final String COL_DIM_LABEL = "dimLabel";
    private static final String COL_PROJ = "proj";
    private static final String COL_MONTH = "month";
    private static final String COL_ABNORMAL_TEXT = "abnormalCategoryText";
    private static final String COL_CMP_CURRENT = "compareCurrent";
    private static final String COL_CMP_BASE = "compareBase";
    private static final String COL_CMP_DIFF = "compareDiff";
    private static final String COL_CMP_RATE = "compareRate";
    private static final String KEY_PROJ_BALANCE = "projectBalance";

    private static final Map<String, String> ABNORMAL_LABELS = Map.of(
            "loss", "亏损",
            "cost_over", "成本超预期",
            "overdue", "回款逾期",
            "settlement_missing", "结算缺失");

    private static final Map<String, Function<OperatingProjectRowView, String>> OVERVIEW_METRICS =
            buildOverviewGetters();

    private static final Map<String, Function<OperatingAnalysisMetricsView, String>> ANALYSIS_METRICS =
            buildAnalysisGetters();

    private SettleOperatingExportFilterSupport() {
    }

    static List<OperatingProjectRowView> filterOverview(List<OperatingProjectRowView> rows,
            Set<String> hidden, OperatingExportRequest req) {
        if (!OaTexts.hasText(req.colFilters()) && !OaTexts.hasText(req.sortKey())) {
            return rows;
        }
        return TableMemoryFilterSupport.filterAndSort(rows, overviewRegistry(), hidden,
                req.colFilters(), req.sortKey(), req.sortDir(), overviewAccessors());
    }

    static List<OperatingAnalysisRowView> filterAnalysis(List<OperatingAnalysisRowView> rows,
            Set<String> hidden, OperatingExportRequest req) {
        if (!OaTexts.hasText(req.colFilters()) && !OaTexts.hasText(req.sortKey())) {
            return rows;
        }
        String metric = OaTexts.hasText(req.sort()) ? req.sort() : KEY_PROJ_BALANCE;
        return TableMemoryFilterSupport.filterAndSort(rows, analysisRegistry(), hidden,
                req.colFilters(), req.sortKey(), req.sortDir(), analysisAccessors(metric));
    }

    private static TableFilterRegistry overviewRegistry() {
        TableFilterRegistry.Builder b = TableFilterRegistry.builder()
                .textCol(COL_PROJ_NAME, COL_PROJ_NAME)
                .textCol(COL_CUSTOMER_SHORT, COL_CUSTOMER_SHORT)
                .textCol(COL_INDUSTRY, COL_INDUSTRY)
                .textCol(COL_OWNER, COL_OWNER)
                .multiCol(COL_BIZ_MONTHS, COL_BIZ_MONTHS)
                .textCol(COL_ACCOUNTING_STATE, COL_ACCOUNTING_STATE)
                .multiCol(COL_ABNORMAL_CATS, COL_ABNORMAL_CATS);
        OVERVIEW_METRICS.keySet().forEach(k -> b.numberCol(k, k));
        return b.build();
    }

    private static Map<String, ColumnAccessor<OperatingProjectRowView>> overviewAccessors() {
        Map<String, ColumnAccessor<OperatingProjectRowView>> map = new LinkedHashMap<>();
        map.put(COL_PROJ_NAME, ColumnAccessor.scalar(
                r -> OaTexts.hasText(r.projectName()) ? r.projectName() : OaTexts.text(r.proj())));
        map.put(COL_CUSTOMER_SHORT, ColumnAccessor.scalar(r -> OaTexts.text(r.customerShort())));
        map.put(COL_INDUSTRY, ColumnAccessor.scalar(r -> OaTexts.text(r.industry())));
        map.put(COL_OWNER, ColumnAccessor.scalar(r -> OaTexts.text(r.owner())));
        map.put(COL_BIZ_MONTHS, ColumnAccessor.multi(
                r -> r.businessMonths() == null ? List.of() : r.businessMonths(),
                r -> String.join("、", r.businessMonths() == null ? List.of() : r.businessMonths())));
        map.put(COL_ACCOUNTING_STATE, ColumnAccessor.scalar(
                r -> r.forecast() == null ? EMPTY : OaTexts.text(r.forecast().accountingStateText())));
        map.put(COL_ABNORMAL_CATS, ColumnAccessor.multi(
                r -> abnormalLabelList(r.abnormalCategories()),
                r -> String.join("、", abnormalLabelList(r.abnormalCategories()))));
        OVERVIEW_METRICS.forEach((k, fn) -> map.put(k, ColumnAccessor.scalar(fn::apply)));
        return map;
    }

    private static TableFilterRegistry analysisRegistry() {
        TableFilterRegistry.Builder b = TableFilterRegistry.builder()
                .numberCol(COL_RANK, COL_RANK)
                .textCol(COL_DIM_LABEL, COL_DIM_LABEL)
                .textCol(COL_PROJ, COL_PROJ)
                .textCol(COL_CUSTOMER_SHORT, COL_CUSTOMER_SHORT)
                .textCol(COL_INDUSTRY, COL_INDUSTRY)
                .textCol(COL_OWNER, COL_OWNER)
                .monthCol(COL_MONTH, COL_MONTH)
                .textCol(COL_ABNORMAL_TEXT, COL_ABNORMAL_TEXT)
                .numberCol(COL_CMP_CURRENT, COL_CMP_CURRENT)
                .numberCol(COL_CMP_BASE, COL_CMP_BASE)
                .numberCol(COL_CMP_DIFF, COL_CMP_DIFF)
                .numberCol(COL_CMP_RATE, COL_CMP_RATE);
        ANALYSIS_METRICS.keySet().forEach(k -> b.numberCol(k, k));
        return b.build();
    }

    private static Map<String, ColumnAccessor<OperatingAnalysisRowView>> analysisAccessors(
            String metric) {
        Map<String, ColumnAccessor<OperatingAnalysisRowView>> map = new LinkedHashMap<>();
        map.put(COL_RANK, ColumnAccessor.scalar(OperatingAnalysisRowView::rank));
        map.put(COL_DIM_LABEL, ColumnAccessor.scalar(r -> OaTexts.text(r.dimLabel())));
        map.put(COL_PROJ, ColumnAccessor.scalar(r -> OaTexts.text(r.proj())));
        map.put(COL_CUSTOMER_SHORT, ColumnAccessor.scalar(r -> OaTexts.text(r.customerShort())));
        map.put(COL_INDUSTRY, ColumnAccessor.scalar(r -> OaTexts.text(r.industry())));
        map.put(COL_OWNER, ColumnAccessor.scalar(r -> OaTexts.text(r.owner())));
        map.put(COL_MONTH, ColumnAccessor.scalar(r -> OaTexts.text(r.month())));
        map.put(COL_ABNORMAL_TEXT, ColumnAccessor.scalar(SettleOperatingExportFilterSupport::abnormalTextOf));
        map.put(COL_CMP_CURRENT, ColumnAccessor.scalar(r -> analysisMetric(r.current(), metric)));
        map.put(COL_CMP_BASE, ColumnAccessor.scalar(r -> compareBase(r, metric)));
        map.put(COL_CMP_DIFF, ColumnAccessor.scalar(r -> compareDiff(r, metric)));
        map.put(COL_CMP_RATE, ColumnAccessor.scalar(r -> compareRate(r, metric)));
        ANALYSIS_METRICS.keySet().forEach(
                k -> map.put(k, ColumnAccessor.scalar(r -> analysisMetric(r.current(), k))));
        return map;
    }

    private static Map<String, Function<OperatingProjectRowView, String>> buildOverviewGetters() {
        Map<String, Function<OperatingProjectRowView, String>> map = new LinkedHashMap<>();
        map.put("revenueLatestAmount", r -> forecastVal(r, OperatingForecastView::revenueLatestAmount));
        map.put("expectedBalanceAmount", r -> forecastVal(r, OperatingForecastView::expectedBalanceAmount));
        map.put("projectReceivable", r -> periodVal(r, OperatingMetricsView::projectReceivable));
        map.put("customerReceived", r -> periodVal(r, OperatingMetricsView::customerReceived));
        map.put("supplierPayable", r -> periodVal(r, OperatingMetricsView::supplierPayable));
        map.put("supplierPaid", r -> periodVal(r, OperatingMetricsView::supplierPaid));
        map.put("otherPayable", r -> periodVal(r, OperatingMetricsView::otherPayable));
        map.put("projectPayable", r -> periodVal(r, OperatingMetricsView::projectPayable));
        map.put("internalBaseCost", r -> periodVal(r, OperatingMetricsView::internalBaseCost));
        map.put("dualDiff", r -> periodVal(r, OperatingMetricsView::dualDiff));
        map.put(KEY_PROJ_BALANCE, r -> periodVal(r, OperatingMetricsView::projectBalance));
        map.put("projectUnsettled", r -> periodVal(r, OperatingMetricsView::projectUnsettled));
        return Map.copyOf(map);
    }

    private static Map<String, Function<OperatingAnalysisMetricsView, String>> buildAnalysisGetters() {
        Map<String, Function<OperatingAnalysisMetricsView, String>> map = new LinkedHashMap<>();
        map.put("projectReceivable", OperatingAnalysisMetricsView::projectReceivable);
        map.put("customerReceived", OperatingAnalysisMetricsView::customerReceived);
        map.put("supplierPayable", OperatingAnalysisMetricsView::supplierPayable);
        map.put("supplierPaid", OperatingAnalysisMetricsView::supplierPaid);
        map.put("supplierPaidCash", OperatingAnalysisMetricsView::supplierPaidCash);
        map.put("supplierActualUnpaid", OperatingAnalysisMetricsView::supplierActualUnpaid);
        map.put("projectUnsettled", OperatingAnalysisMetricsView::projectUnsettled);
        map.put(KEY_PROJ_BALANCE, OperatingAnalysisMetricsView::projectBalance);
        map.put("internalBaseCost", OperatingAnalysisMetricsView::internalBaseCost);
        map.put("expenseAmount", OperatingAnalysisMetricsView::expenseAmount);
        map.put("expenseCashPaid", OperatingAnalysisMetricsView::expenseCashPaid);
        map.put("overdueAmount", OperatingAnalysisMetricsView::overdueAmount);
        return Map.copyOf(map);
    }

    private static String forecastVal(OperatingProjectRowView row,
            Function<OperatingForecastView, String> getter) {
        return row.forecast() == null ? null : getter.apply(row.forecast());
    }

    private static String periodVal(OperatingProjectRowView row,
            Function<OperatingMetricsView, String> getter) {
        return row.period() == null ? null : getter.apply(row.period());
    }

    private static String abnormalTextOf(OperatingAnalysisRowView r) {
        if (OaTexts.hasText(r.abnormalCategoryText())) {
            return r.abnormalCategoryText();
        }
        String code = OaTexts.text(r.abnormalCategory());
        return ABNORMAL_LABELS.getOrDefault(code, code);
    }

    private static List<String> abnormalLabelList(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return List.of();
        }
        return codes.stream().map(c -> ABNORMAL_LABELS.getOrDefault(c, c)).toList();
    }

    private static String analysisMetric(OperatingAnalysisMetricsView m, String key) {
        Function<OperatingAnalysisMetricsView, String> getter = m == null ? null : ANALYSIS_METRICS.get(key);
        return getter == null ? null : getter.apply(m);
    }

    private static String compareBase(OperatingAnalysisRowView r, String metric) {
        OperatingAnalysisMetricsView base = r.previousPeriod() != null ? r.previousPeriod() : r.yearAgo();
        return analysisMetric(base, metric);
    }

    private static BigDecimal compareDiff(OperatingAnalysisRowView r, String metric) {
        BigDecimal cur = OaTexts.num(analysisMetric(r.current(), metric));
        BigDecimal base = OaTexts.num(compareBase(r, metric));
        return cur == null || base == null ? null : cur.subtract(base);
    }

    private static BigDecimal compareRate(OperatingAnalysisRowView r, String metric) {
        BigDecimal cur = OaTexts.num(analysisMetric(r.current(), metric));
        BigDecimal base = OaTexts.num(compareBase(r, metric));
        if (cur == null || base == null || base.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        return cur.subtract(base).divide(base.abs(), 8, RoundingMode.HALF_UP);
    }
}
