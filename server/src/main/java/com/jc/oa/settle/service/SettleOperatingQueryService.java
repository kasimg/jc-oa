package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.dto.OperatingBoardQuery;
import com.jc.oa.settle.dto.OperatingProjectRowView;
import com.jc.oa.settle.dto.OperatingSummaryView;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.Filters;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.ProjectFact;
import com.jc.oa.settle.service.SettleOperatingExpenseQuery.PendingPublic;
import com.jc.oa.settle.service.SettleOperatingSource.Base;
import com.jc.oa.settle.service.SettleOperatingSource.WindowResult;
import com.jc.oa.settle.service.SettleOperatingSupplierSupport.SupplierFacts;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 经营总览与汇总读服务 (ticket 08):
 * 项目行 (operatingOverview) 与汇总 (operatingSummary) 共用一次装载与口径;
 * 发生额按统计期累计, 全期预估整项展示不逐月叠加, 待收待付取期末;
 * 供应商三口径分开 (逐笔实付/项目口径实付/实际未付余额), 待归属与公共费用独立列示.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleOperatingQueryService {

    private final SettleOperatingSource loader;
    private final SettleOperatingExpenseQuery expenseQuery;
    private final RoleViewSource roleViews;

    public List<OperatingProjectRowView> overview(OperatingBoardQuery query) {
        Base base = base(query);
        WindowResult window = loader.window(base, base.period());
        return window.facts().stream().map(SettleOperatingAssembler::projectRow).toList();
    }

    public OperatingSummaryView summary(OperatingBoardQuery query) {
        Base base = base(query);
        WindowResult window = loader.window(base, base.period());
        List<ProjectFact> facts = window.facts();
        PendingPublic pp = expenseQuery.pendingPublic(base.expenses(), base.period());
        boolean allScope = base.visibleProjects() == null;
        SupplierPart sp = supplierPart(allScope, window.supplierFacts());
        ExpensePart ep = expensePart(allScope, pp);
        Counts counts = countsOf(facts);
        return new OperatingSummaryView(base.period().type(), base.period().from(), base.period().to(),
                base.period().months(), base.period().fullPeriod(), base.asOf().toString(),
                facts.size(), SettleOperatingConstants.FORECAST_SCOPE_FULL,
                SettleOperatingConstants.FORECAST_LABEL_FULL,
                SettleOperatingAssembler.summaryForecast(facts),
                SettleOperatingAssembler.summaryMetrics(facts),
                sp.paidCash(), sp.actualUnpaid(), sp.billUnpaid(), sp.unbilled(), sp.formed(),
                sp.partial(), ep.pendingAmount(), ep.pendingCount(), ep.pendingCash(),
                ep.publicAmount(), ep.publicCount(), ep.publicCash(),
                counts.loss(), counts.costOver(), counts.overdue(), counts.missing(),
                counts.pendingCollection(), SettleOperatingAssembler.money(counts.overdueAmount()));
    }

    private Base base(OperatingBoardQuery q) {
        Filters filters = Filters.of(q.project(), q.customer(), q.industry(), q.owner(),
                q.supplier(), q.payer(), q.accountingState());
        return loader.loadBase(q.periodType(), q.month(), q.from(), q.to(), filters, q.asOf(),
                roleViews.current());
    }

    private static SupplierPart supplierPart(boolean allScope, SupplierFacts sf) {
        if (!allScope) {
            return new SupplierPart(null, null, null, null, null, null);
        }
        return new SupplierPart(SettleOperatingAssembler.money(sf.paidCashTotal()),
                SettleOperatingAssembler.money(sf.actualUnpaidTotal()),
                SettleOperatingAssembler.money(sf.billUnpaidTotal()),
                SettleOperatingAssembler.money(sf.unbilledTotal()),
                SettleOperatingAssembler.money(sf.formedTotal()),
                SettleOperatingAssembler.money(sf.partialTotal()));
    }

    private static ExpensePart expensePart(boolean allScope, PendingPublic pp) {
        if (!allScope) {
            return new ExpensePart(null, 0, null, null, 0, null);
        }
        return new ExpensePart(SettleOperatingAssembler.money(pp.pendingAmount()), pp.pendingCount(),
                SettleOperatingAssembler.money(pp.pendingCash()),
                SettleOperatingAssembler.money(pp.publicAmount()), pp.publicCount(),
                SettleOperatingAssembler.money(pp.publicCash()));
    }

    private record SupplierPart(String paidCash, String actualUnpaid, String billUnpaid,
            String unbilled, String formed, String partial) {
    }

    private record ExpensePart(String pendingAmount, int pendingCount, String pendingCash,
            String publicAmount, int publicCount, String publicCash) {
    }

    private static Counts countsOf(List<ProjectFact> facts) {
        int loss = 0;
        int costOver = 0;
        int overdue = 0;
        int missing = 0;
        int pendingCollection = 0;
        BigDecimal overdueAmount = BigDecimal.ZERO;
        for (ProjectFact f : facts) {
            loss += f.loss() ? 1 : 0;
            costOver += f.costOverForecast() ? 1 : 0;
            overdue += f.overdueCollection() ? 1 : 0;
            missing += f.settlementMissing() ? 1 : 0;
            pendingCollection += f.pendingCollectionCount();
            overdueAmount = overdueAmount.add(OaMoneyUtils.cents(f.overdueAmount()));
        }
        return new Counts(loss, costOver, overdue, missing, pendingCollection,
                OaMoneyUtils.cents(overdueAmount));
    }

    private record Counts(int loss, int costOver, int overdue, int missing,
            int pendingCollection, BigDecimal overdueAmount) {
    }
}
