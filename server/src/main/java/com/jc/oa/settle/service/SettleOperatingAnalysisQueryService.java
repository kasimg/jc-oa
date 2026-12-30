package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.dto.OperatingAnalysisMetricsView;
import com.jc.oa.settle.dto.OperatingAnalysisRowView;
import com.jc.oa.settle.dto.OperatingBoardQuery;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.Filters;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.ProjectFact;
import com.jc.oa.settle.service.SettleOperatingAnalysisGroupSupport.GroupRow;
import com.jc.oa.settle.service.SettleOperatingExpenseQuery.PendingPublic;
import com.jc.oa.settle.service.SettleOperatingSource.Base;
import com.jc.oa.settle.service.SettleOperatingSource.WindowResult;
import com.jc.oa.settle.service.SettleOperatingMetricsSupport.MetricsAcc;
import com.jc.oa.settle.service.SettleOperatingPeriodSupport.PeriodSpec;
import com.jc.oa.settle.service.SettleOperatingSupplierSupport.SupplierRow;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.settle.service.SettleOperatingAnalysisRowSupport.expenseRow;
import static com.jc.oa.settle.service.SettleOperatingAnalysisRowSupport.groupRow;
import static com.jc.oa.settle.service.SettleOperatingAnalysisRowSupport.internalBaseRow;
import static com.jc.oa.settle.service.SettleOperatingAnalysisRowSupport.isCostOrFunding;
import static com.jc.oa.settle.service.SettleOperatingAnalysisRowSupport.normalizeDimension;
import static com.jc.oa.settle.service.SettleOperatingAnalysisRowSupport.normalizeSort;
import static com.jc.oa.settle.service.SettleOperatingAnalysisRowSupport.normalizeView;
import static com.jc.oa.settle.service.SettleOperatingAnalysisRowSupport.sortAndRank;
import static com.jc.oa.settle.service.SettleOperatingAnalysisRowSupport.supplierRow;
import static com.jc.oa.settle.service.SettleOperatingAnalysisRowSupport.withRank;

/**
 * 多维经营分析读服务 (ticket 08): 项目盈亏/客户贡献/供应商支出/资金缺口/异常项目/趋势/成本构成,
 * 维度支持项目/客户/供应商/行业/业务发生时负责人; 本期/环比/同比三段指标; 排名与汇总保留未结算提示;
 * 待归属与公司公共费用在资金/成本视图独立列示; 行裁在服务内按角色项目范围完成.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleOperatingAnalysisQueryService {

    private final SettleOperatingSource loader;
    private final SettleOperatingExpenseQuery expenseQuery;
    private final RoleViewSource roleViews;

    public List<OperatingAnalysisRowView> analysis(String viewRaw, String dimensionRaw,
            String sortRaw, OperatingBoardQuery query) {
        String view = normalizeView(viewRaw);
        String dimension = normalizeDimension(dimensionRaw, view);
        String sort = normalizeSort(sortRaw, view);
        Filters filters = Filters.of(query.project(), query.customer(), query.industry(),
                query.owner(), query.supplier(), query.payer(), query.accountingState());
        RoleView role = roleViews.current();
        Base base = loader.loadBase(query.periodType(), query.month(), query.from(), query.to(),
                filters, query.asOf(), role);
        WindowResult current = loader.window(base, base.period());
        if (SettleOperatingConstants.VIEW_ABNORMAL.equals(view)) {
            return abnormalRows(base, current);
        }
        if (SettleOperatingConstants.VIEW_TREND.equals(view)) {
            return trendRows(base, dimension, sort);
        }
        return periodRows(base, current, view, dimension, sort);
    }

    private List<OperatingAnalysisRowView> periodRows(Base base, WindowResult current, String view,
            String dimension, String sort) {
        List<OperatingAnalysisRowView> rows;
        if (SettleOperatingConstants.DIM_SUPPLIER.equals(dimension)) {
            rows = supplierRows(base, current, view, sort);
        } else if (SettleOperatingConstants.DIM_EXPENSE.equals(dimension)) {
            rows = expenseRows(base, current, view, sort);
        } else {
            rows = groupedRows(base, current, view, dimension, sort);
        }
        if (isCostOrFunding(view) && !SettleOperatingConstants.DIM_EXPENSE.equals(dimension)) {
            List<OperatingAnalysisRowView> extra = expenseRows(base, current, view, "expenseAmount");
            int rank = rows.size() + 1;
            for (OperatingAnalysisRowView row : extra) {
                rows.add(withRank(row, rank++));
            }
        }
        if (SettleOperatingConstants.VIEW_COST_COMPOSITION.equals(view)
                && (SettleOperatingConstants.DIM_SUPPLIER.equals(dimension)
                        || SettleOperatingConstants.DIM_EXPENSE.equals(dimension))) {
            rows.add(withRank(internalBaseCostRow(base, current, view), rows.size() + 1));
        }
        return rows;
    }

    private OperatingAnalysisRowView internalBaseCostRow(Base base, WindowResult current,
            String view) {
        BigDecimal cur = sumInternalBase(current.facts());
        BigDecimal prev = current.previous() == null ? null
                : sumInternalBase(loader.window(base, current.previous()).facts());
        BigDecimal year = current.yearAgo() == null ? null
                : sumInternalBase(loader.window(base, current.yearAgo()).facts());
        return internalBaseRow(base, view, cur, prev, year);
    }

    private static BigDecimal sumInternalBase(List<ProjectFact> facts) {
        BigDecimal total = BigDecimal.ZERO;
        for (ProjectFact f : facts) {
            total = OaMoneyUtils.sum(total, OaTexts.nvl(f.internalBaseCost()));
        }
        return OaMoneyUtils.cents(total);
    }

    private List<OperatingAnalysisRowView> groupedRows(Base base, WindowResult current, String view,
            String dimension, String sort) {
        List<GroupRow> groups = SettleOperatingAnalysisGroupSupport.rows(current.facts(), dimension,
                true);
        Map<String, OperatingAnalysisMetricsView> prev = compareGrouped(base, dimension,
                current.previous());
        Map<String, OperatingAnalysisMetricsView> year = compareGrouped(base, dimension,
                current.yearAgo());
        List<OperatingAnalysisRowView> rows = new ArrayList<>();
        boolean hasPrev = current.previous() != null;
        boolean hasYear = current.yearAgo() != null;
        for (GroupRow g : groups) {
            rows.add(groupRow(base, view, dimension, g, "", SettleOperatingConstants.FORECAST_SCOPE_FULL,
                    hasPrev ? prev.getOrDefault(g.key(), SettleOperatingMetricsSupport.empty()) : null,
                    hasYear ? year.getOrDefault(g.key(), SettleOperatingMetricsSupport.empty()) : null));
        }
        return sortAndRank(rows, sort);
    }

    private Map<String, OperatingAnalysisMetricsView> compareGrouped(Base base, String dimension,
            PeriodSpec spec) {
        if (spec == null) {
            return Map.of();
        }
        WindowResult wr = loader.window(base, spec);
        return SettleOperatingAnalysisGroupSupport.metricsMap(wr.facts(), dimension, false);
    }

    private List<OperatingAnalysisRowView> supplierRows(Base base, WindowResult current, String view,
            String sort) {
        Map<String, OperatingAnalysisMetricsView> prev = compareSupplier(base, current.previous());
        Map<String, OperatingAnalysisMetricsView> year = compareSupplier(base, current.yearAgo());
        List<OperatingAnalysisRowView> rows = new ArrayList<>();
        boolean hasPrev = current.previous() != null;
        boolean hasYear = current.yearAgo() != null;
        for (SupplierRow sr : current.supplierFacts().bySup().values()) {
            rows.add(supplierRow(base, view, sr, "", SettleOperatingConstants.FORECAST_SCOPE_FULL,
                    hasPrev ? prev.getOrDefault(sr.sup(), SettleOperatingMetricsSupport.empty()) : null,
                    hasYear ? year.getOrDefault(sr.sup(), SettleOperatingMetricsSupport.empty()) : null));
        }
        return sortAndRank(rows, sort);
    }

    private Map<String, OperatingAnalysisMetricsView> compareSupplier(Base base, PeriodSpec spec) {
        if (spec == null) {
            return Map.of();
        }
        Map<String, OperatingAnalysisMetricsView> out = new LinkedHashMap<>();
        for (SupplierRow sr : loader.window(base, spec).supplierFacts().bySup().values()) {
            out.put(sr.sup(), MetricsAcc.fromSupplier(sr).view());
        }
        return out;
    }

    private List<OperatingAnalysisRowView> expenseRows(Base base, WindowResult current, String view,
            String sort) {
        PendingPublic pp = expenseQuery.pendingPublic(base.expenses(), base.period());
        PendingPublic prev = pendingPublicAt(base, current.previous());
        PendingPublic year = pendingPublicAt(base, current.yearAgo());
        List<OperatingAnalysisRowView> rows = new ArrayList<>();
        rows.add(expenseRowFor(base, view, true, pp, prev, year));
        rows.add(expenseRowFor(base, view, false, pp, prev, year));
        return sortAndRank(rows, sort);
    }

    private OperatingAnalysisRowView expenseRowFor(Base base, String view, boolean pending,
            PendingPublic current, PendingPublic prev, PendingPublic year) {
        String key = pick(pending, SettleOperatingConstants.EXPENSE_PENDING,
                SettleOperatingConstants.EXPENSE_PUBLIC);
        String label = pick(pending, SettleOperatingConstants.EXPENSE_PENDING_TEXT,
                SettleOperatingConstants.EXPENSE_PUBLIC_TEXT);
        BigDecimal amount = expenseAmount(current, pending);
        BigDecimal cash = expenseCash(current, pending);
        BigDecimal prevAmount = prev == null ? null : expenseAmount(prev, pending);
        BigDecimal prevCash = prev == null ? null : expenseCash(prev, pending);
        BigDecimal yearAmount = year == null ? null : expenseAmount(year, pending);
        BigDecimal yearCash = year == null ? null : expenseCash(year, pending);
        return expenseRow(base, view, key, label, amount, cash, prevAmount, prevCash, yearAmount,
                yearCash);
    }

    private static BigDecimal expenseAmount(PendingPublic pp, boolean pending) {
        return pick(pending, pp.pendingAmount(), pp.publicAmount());
    }

    private static BigDecimal expenseCash(PendingPublic pp, boolean pending) {
        return pick(pending, pp.pendingCash(), pp.publicCash());
    }

    private static <T> T pick(boolean pending, T pendingValue, T publicValue) {
        return pending ? pendingValue : publicValue;
    }

    private PendingPublic pendingPublicAt(Base base, PeriodSpec spec) {
        return spec == null ? null : expenseQuery.pendingPublic(base.expenses(), spec);
    }

    private List<OperatingAnalysisRowView> trendRows(Base base, String dimension, String sort) {
        List<OperatingAnalysisRowView> out = new ArrayList<>();
        for (String month : base.period().months()) {
            PeriodSpec spec = loader.singleMonth(base.period(), month);
            WindowResult wr = loader.window(base, spec);
            out.addAll(trendMonthRows(base, wr, dimension, sort, month));
        }
        out.sort(Comparator.comparing(OperatingAnalysisRowView::month)
                .thenComparingInt(OperatingAnalysisRowView::rank)
                .thenComparing(OperatingAnalysisRowView::dimKey));
        return out;
    }

    private List<OperatingAnalysisRowView> trendMonthRows(Base base, WindowResult wr,
            String dimension, String sort, String month) {
        if (SettleOperatingConstants.DIM_SUPPLIER.equals(dimension)) {
            List<OperatingAnalysisRowView> rows = new ArrayList<>();
            for (SupplierRow sr : wr.supplierFacts().bySup().values()) {
                rows.add(supplierRow(base, SettleOperatingConstants.VIEW_TREND, sr, month, "", null,
                        null));
            }
            return sortAndRank(rows, sort);
        }
        if (SettleOperatingConstants.DIM_EXPENSE.equals(dimension)) {
            PendingPublic pp = expenseQuery.pendingPublic(base.expenses(), wr.spec());
            List<OperatingAnalysisRowView> rows = new ArrayList<>();
            rows.add(expenseRowFor(base, SettleOperatingConstants.VIEW_TREND, true, pp, null, null));
            rows.add(expenseRowFor(base, SettleOperatingConstants.VIEW_TREND, false, pp, null, null));
            return sortAndRank(rows, sort);
        }
        List<GroupRow> groups = SettleOperatingAnalysisGroupSupport.rows(wr.facts(), dimension, false);
        List<OperatingAnalysisRowView> rows = new ArrayList<>();
        for (GroupRow g : groups) {
            rows.add(groupRow(base, SettleOperatingConstants.VIEW_TREND, dimension, g, month, "",
                    null, null));
        }
        return sortAndRank(rows, sort);
    }

    private List<OperatingAnalysisRowView> abnormalRows(Base base, WindowResult current) {
        List<OperatingAnalysisRowView> rows = new ArrayList<>();
        for (ProjectFact fact : current.facts()) {
            for (String category : fact.abnormalCategories()) {
                rows.add(SettleOperatingAnalysisRowSupport.abnormalRow(base, fact, category));
            }
        }
        rows.sort(Comparator.comparingInt((OperatingAnalysisRowView r) ->
                        SettleOperatingConstants.abnormalOrder(r.abnormalCategory()))
                .thenComparing(r -> OaTexts.text(r.proj())));
        int rank = 1;
        List<OperatingAnalysisRowView> out = new ArrayList<>();
        for (OperatingAnalysisRowView row : rows) {
            out.add(withRank(row, rank++));
        }
        return out;
    }
}
