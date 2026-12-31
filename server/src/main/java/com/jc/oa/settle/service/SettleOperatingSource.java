package com.jc.oa.settle.service;

import com.jc.oa.accounting.dto.ProjectForecastRowView;
import com.jc.oa.accounting.service.ProjectForecastQueryService;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.Filters;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.ProjectFact;
import com.jc.oa.settle.service.SettleOperatingExpenseQuery.ProjectCash;
import com.jc.oa.settle.service.SettleOperatingPeriodSupport.PeriodSpec;
import com.jc.oa.settle.service.SettleOperatingSupplierSupport.SupplierFacts;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 经营分析取数编排 (ticket 08): 一次装载台账/预估/费用/供应商事实, 统计期与窗口切换复用同一装载;
 * 项目范围 (mine 角色) 在装载时按可见项目集裁剪; 全周期窗口按数据边界回填起止月。
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class SettleOperatingSource {

    private final SettleReconcileSource source;
    private final SettleReconcileLedgerQueryService ledgerService;
    private final SettleOtherPayableQuery otherPayables;
    private final SettleOperatingPeriodSupport periodSupport;
    private final SettleOperatingExpenseQuery expenseQuery;
    private final SettleOperatingSupplierQuery supplierQuery;
    private final ProjectForecastQueryService forecastQuery;
    private final ProjectRowsSource projectRows;
    private final PointGate pointGate;

    static final class Base {
        private final SettleReconcileSource.Snapshot snap;
        private final SettleOperatingExpenseQuery.Facts expenses;
        private final Map<String, ProjectForecastRowView> forecasts;
        private final PeriodSpec period;
        private final LocalDate asOf;
        private final Filters filters;
        private final Set<String> visibleProjects;

        Base(SettleReconcileSource.Snapshot snap, SettleOperatingExpenseQuery.Facts expenses,
                Map<String, ProjectForecastRowView> forecasts, PeriodSpec period, LocalDate asOf,
                Filters filters, Set<String> visibleProjects) {
            this.snap = snap;
            this.expenses = expenses;
            this.forecasts = forecasts;
            this.period = period;
            this.asOf = asOf;
            this.filters = filters;
            this.visibleProjects = visibleProjects;
        }

        SettleReconcileSource.Snapshot snap() {
            return snap;
        }

        SettleOperatingExpenseQuery.Facts expenses() {
            return expenses;
        }

        Map<String, ProjectForecastRowView> forecasts() {
            return forecasts;
        }

        PeriodSpec period() {
            return period;
        }

        LocalDate asOf() {
            return asOf;
        }

        Filters filters() {
            return filters;
        }

        Set<String> visibleProjects() {
            return visibleProjects;
        }
    }

    static final class WindowResult {
        private final PeriodSpec spec;
        private final List<ProjectFact> facts;
        private final SupplierFacts supplierFacts;
        private final Map<Long, ProjectCash> cashByProject;
        private final PeriodSpec previous;
        private final PeriodSpec yearAgo;

        WindowResult(PeriodSpec spec, List<ProjectFact> facts, SupplierFacts supplierFacts,
                Map<Long, ProjectCash> cashByProject, PeriodSpec previous, PeriodSpec yearAgo) {
            this.spec = spec;
            this.facts = facts;
            this.supplierFacts = supplierFacts;
            this.cashByProject = cashByProject;
            this.previous = previous;
            this.yearAgo = yearAgo;
        }

        PeriodSpec spec() {
            return spec;
        }

        List<ProjectFact> facts() {
            return facts;
        }

        SupplierFacts supplierFacts() {
            return supplierFacts;
        }

        Map<Long, ProjectCash> cashByProject() {
            return cashByProject;
        }

        PeriodSpec previous() {
            return previous;
        }

        PeriodSpec yearAgo() {
            return yearAgo;
        }
    }

    /** 当前会话角色可见项目集: null = 全量 (act:project.tab.all); 空集 = 无项目; 供应商会话/空身份恒空 */
    Set<String> visibleProjects(RoleView role) {
        if (role == null || role.supplierSession()) {
            return Set.of();
        }
        if (pointGate.holds(ProjectTabScopeRules.TAB_ALL)) {
            return null;
        }
        return Set.copyOf(ProjectTabScopeRules.visibleProjectIds(projectRows.projectRows(),
                role.nickname(), pointGate.heldPoints()));
    }

    Base loadBase(String periodType, String month, String from, String to, Filters filters,
            String asOfRaw, RoleView role) {
        PeriodSpec period = periodSupport.resolve(periodType, month, from, to);
        Set<String> visible = visibleProjects(role);
        LocalDate asOf = periodSupport.asOf(asOfRaw);
        SettleReconcileSource.Snapshot snap = source.load();
        SettleOperatingExpenseQuery.Facts expenses = expenseQuery.load();
        Map<String, ProjectForecastRowView> forecasts = forecasts();
        if (period.fullPeriod()) {
            Set<String> otherMonths = new LinkedHashSet<>();
            for (var key : otherPayables.totalsByProjectMonth().keySet()) {
                otherMonths.add(key.month());
            }
            String[] bounds = SettleOperatingBoundsSupport.bounds(snap, otherMonths,
                    expenseQuery.touchedMonths(expenses));
            period = periodSupport.withBounds(period, bounds[0], bounds[1]);
        }
        return new Base(snap, expenses, forecasts, period, asOf, filters, visible);
    }

    WindowResult window(Base base, PeriodSpec spec) {
        Set<String> stateProjects = stateProjects(base);
        List<ReconcileLedgerRowView> ledgerRows = ledgerService.ledger(spec.from(), spec.to(), null,
                base.filters().project(), base.filters().customer(), base.filters().industry(), null,
                base.filters().owner(), null, base.filters().payer(), base.filters().supplier(),
                null);
        if (stateProjects != null) {
            ledgerRows = ledgerRows.stream().filter(row -> stateProjects.contains(row.proj()))
                    .toList();
        }
        Set<String> scopeProjects = intersect(base.visibleProjects(), stateProjects);
        Set<String> allowed = supplierAllowedProjects(base, scopeProjects);
        SupplierFacts supplierFacts = supplierQuery.compute(base.snap(), spec, base.filters().supplier(),
                base.filters().payer(), base.filters().project(), allowed);
        Map<Long, Set<String>> expenseCashMonths = expenseQuery.projectCashMonths(base.expenses(), spec);
        Map<Long, ProjectCash> cashByProject = cashByProject(base, spec, ledgerRows, expenseCashMonths,
                supplierFacts);
        List<ProjectFact> facts = SettleOperatingAggregateSupport.build(spec, base.asOf(), base.snap(),
                ledgerRows, base.forecasts(), expenseCashMonths, cashByProject, supplierFacts,
                base.filters(), scopeProjects);
        return new WindowResult(spec, facts, supplierFacts, cashByProject,
                periodSupport.previous(spec), periodSupport.yearAgo(spec));
    }

    /** 经营核算状态筛选: 命中的项目编号集; 未筛选返回 null */
    private Set<String> stateProjects(Base base) {
        String state = base.filters().accountingState();
        if (state.isEmpty()) {
            return null;
        }
        Set<String> out = new LinkedHashSet<>();
        for (var entry : base.forecasts().entrySet()) {
            if (state.equals(entry.getValue().accountingState())) {
                out.add(entry.getKey());
            }
        }
        return out;
    }

    private static Set<String> intersect(Set<String> a, Set<String> b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        Set<String> out = new LinkedHashSet<>(a);
        out.retainAll(b);
        return out;
    }

    PeriodSpec singleMonth(PeriodSpec period, String month) {
        return periodSupport.singleMonth(month);
    }

    /** 客户/行业/负责人筛选的供应商未付项目集: 取快照全量项目元数据推导, 不限于本期有台账流水的项目 */
    private Set<String> supplierAllowedProjects(Base base, Set<String> scopeProjects) {
        boolean narrow = !base.filters().customer().isEmpty() || !base.filters().industry().isEmpty()
                || !base.filters().owner().isEmpty();
        if (!narrow) {
            return scopeProjects;
        }
        Set<String> out = new LinkedHashSet<>();
        for (LedgerProjectRef p : base.snap().projects) {
            String proj = OaTexts.text(p.pcode());
            if (proj.isEmpty() || (scopeProjects != null && !scopeProjects.contains(proj))) {
                continue;
            }
            List<String> owners = SettleCustomerPeriodMapping.ownersOf(p.owners(), p.bizOwner());
            SettleReconcileSupport.Metadata meta = new SettleReconcileSupport.Metadata(
                    OaTexts.text(p.pname()),
                    p.customerId() == null ? "" : String.valueOf(p.customerId()),
                    OaTexts.text(p.customerName()), OaTexts.text(p.customerShort()),
                    OaTexts.text(p.industry()), List.of(),
                    SettleCustomerPeriodMapping.primaryOwner(owners), owners,
                    OaTexts.text(p.pm()), "", List.of(), false);
            if (SettleReconcileSupport.matches(meta, proj, base.filters().ledgerFilters())) {
                out.add(proj);
            }
        }
        return out;
    }

    private Map<Long, ProjectCash> cashByProject(Base base, PeriodSpec spec,
            List<ReconcileLedgerRowView> ledgerRows, Map<Long, Set<String>> expenseCashMonths,
            SupplierFacts supplierFacts) {
        Set<Long> candidates = SettleOperatingBoundsSupport.cashCandidates(base.snap(), ledgerRows,
                expenseCashMonths, supplierFacts);
        Map<Long, ProjectCash> out = new LinkedHashMap<>();
        for (Long pid : candidates) {
            ProjectCash cash = expenseQuery.projectCash(base.expenses(), pid, spec);
            if (cash.expenseCash().signum() != 0 || cash.reimCash().signum() != 0) {
                out.put(pid, cash);
            }
        }
        return out;
    }

    private Map<String, ProjectForecastRowView> forecasts() {
        Map<String, ProjectForecastRowView> out = new LinkedHashMap<>();
        for (ProjectForecastRowView row : forecastQuery.rows(null)) {
            out.put(OaTexts.text(row.project()), row);
        }
        return out;
    }

}
