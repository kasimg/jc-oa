package com.jc.oa.accounting.service;

import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.mapper.AccountingProjectRefMapper.ProjectRef;
import com.jc.oa.accounting.mapping.ProjectForecastMapping;
import com.jc.oa.accounting.service.ProjectAccountingFactsSupport.InternalBaseFacts;
import com.jc.oa.accounting.service.ProjectAccountingFactsSupport.Latest;
import com.jc.oa.accounting.service.ProjectAccountingFactsSupport.OriginalFacts;
import com.jc.oa.accounting.service.ProjectAccountingFactsSupport.OtherFacts;
import com.jc.oa.accounting.service.ProjectAccountingFactsSupport.Outcome;
import com.jc.oa.accounting.service.ProjectAccountingFactsSupport.RemainingFacts;
import com.jc.oa.accounting.service.ProjectAccountingFactsSupport.RevFacts;
import com.jc.oa.accounting.service.ProjectAccountingFactsSupport.SupplierFacts;
import com.jc.oa.accounting.service.ProjectAccountingSource.Snapshot;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Set;

/**
 * 项目经营核算纯计算单源: 组合已确认收入/供应商成本/其他费用、经营核算状态 (工作已结束 +
 * 三类确认)、原始/剩余/最新预估与偏差、预计结余、结算缺失月份与结果判定。
 */
final class ProjectAccountingCalcSupport {

    private ProjectAccountingCalcSupport() {
    }

    static ProjectAccountingResult compute(Snapshot snap) {
        ProjectRef project = snap.project();
        RevFacts rev = ProjectAccountingFactsSupport.revFacts(snap.customers());
        SupplierFacts sup = ProjectAccountingFactsSupport.supplierFacts(snap.applies());
        OtherFacts other = ProjectAccountingFactsSupport.otherFacts(snap.reims(), snap.expenses(),
                snap.linkedReims());
        InternalBaseFacts internalBase = ProjectAccountingFactsSupport.internalBaseFacts(
                snap.internalSettlements());
        OriginalFacts revOrig = ProjectAccountingFactsSupport.originalFacts(snap.originals(),
                ProjectAccountingConstants.KIND_REVENUE);
        OriginalFacts expOrig = ProjectAccountingFactsSupport.originalFacts(snap.originals(),
                ProjectAccountingConstants.KIND_EXPENSE);
        RemainingFacts revRem = ProjectAccountingFactsSupport.remainingFacts(snap.adjustments(),
                ProjectAccountingConstants.KIND_REVENUE);
        RemainingFacts expRem = ProjectAccountingFactsSupport.remainingFacts(snap.adjustments(),
                ProjectAccountingConstants.KIND_EXPENSE);
        boolean revFlag = rev.settled() || confirmed(snap, ProjectAccountingConstants.ITEM_REVENUE);
        boolean supFlag = sup.hasSettledApply()
                || confirmed(snap, ProjectAccountingConstants.ITEM_SUPPLIER_COST);
        boolean otherFlag = other.hasFact()
                || confirmed(snap, ProjectAccountingConstants.ITEM_OTHER_EXPENSE);
        boolean workEnded = ProjectAccountingFactsSupport.workEnded(project);
        String state = stateOf(workEnded, revFlag, supFlag, otherFlag);
        BigDecimal knownCost = OaMoneyUtils.cents(sup.total().add(other.total())
                .add(internalBase.total()));
        Set<String> missingMonths = ProjectAccountingFactsSupport.missingMonths(rev.months(),
                sup.months(), other.months(), internalBase.months());
        boolean settlementMissing = !missingMonths.isEmpty()
                || (!rev.settled() && knownCost.signum() > 0);
        boolean expComplete = supFlag && otherFlag;
        Outcome outcome = ProjectAccountingFactsSupport.outcome(rev, knownCost, settlementMissing,
                expComplete);
        Latest latest = ProjectAccountingFactsSupport.latest(rev, revOrig, revRem, expOrig, expRem,
                knownCost);
        return build(project, workEnded, state, rev, sup, other, internalBase, knownCost,
                missingMonths, settlementMissing, expComplete, revFlag, supFlag, otherFlag, revOrig,
                expOrig, revRem, expRem, latest, outcome, snap);
    }

    private static boolean confirmed(Snapshot snap, String item) {
        return ProjectAccountingFactsSupport.hasConfirm(snap.confirms(), item);
    }

    private static String stateOf(boolean workEnded, boolean rev, boolean sup, boolean other) {
        if (!workEnded) {
            return ProjectAccountingConstants.STATE_RUNNING;
        }
        return rev && sup && other ? ProjectAccountingConstants.STATE_COMPLETED
                : ProjectAccountingConstants.STATE_PENDING;
    }

    private static ProjectAccountingResult build(ProjectRef p, boolean workEnded, String state,
            RevFacts rev, SupplierFacts sup, OtherFacts other, InternalBaseFacts internalBase,
            BigDecimal knownCost, Set<String> missingMonths, boolean settlementMissing,
            boolean expComplete, boolean revFlag, boolean supFlag, boolean otherFlag,
            OriginalFacts revOrig, OriginalFacts expOrig, RemainingFacts revRem,
            RemainingFacts expRem, Latest latest, Outcome out, Snapshot snap) {
        return new ProjectAccountingResult(p.pid(), OaTexts.text(p.pcode()), OaTexts.text(p.pname()),
                p.status(), workEnded, state, ProjectForecastMapping.stateText(state),
                rev.settled(), settlementMissing, new ArrayList<>(missingMonths),
                revFlag, supFlag, otherFlag, expComplete,
                revOrig.known(), money(revOrig.amount()), revOrig.basis(), revOrig.by(), revOrig.at(),
                rev.settled(), rev.settled() ? money(rev.confirmed()) : null,
                revRem.known(), money(revRem.amount()), revRem.basis(), revRem.by(), revRem.at(),
                latest.revKnown(), money(latest.rev()), latest.revDevKnown(), money(latest.revDev()),
                ProjectAccountingFactsSupport.adjustments(snap.adjustments(),
                        ProjectAccountingConstants.KIND_REVENUE),
                expOrig.known(), money(expOrig.amount()), expOrig.basis(), expOrig.by(), expOrig.at(),
                money(knownCost), money(sup.total()), money(other.total()),
                money(internalBase.total()),
                expRem.known(), money(expRem.amount()), expRem.basis(), expRem.by(), expRem.at(),
                latest.expKnown(), money(latest.exp()), latest.expDevKnown(), money(latest.expDev()),
                ProjectAccountingFactsSupport.adjustments(snap.adjustments(),
                        ProjectAccountingConstants.KIND_EXPENSE),
                out.resultState(), ProjectForecastMapping.resultStateText(out.resultState()),
                latest.expectedKnown(), money(latest.expected()),
                out.confirmedBalanceKnown(), money(out.confirmedBalance()),
                ProjectAccountingFactsSupport.confirmRows(snap.confirms()));
    }

    private static String money(BigDecimal value) {
        return ProjectForecastMapping.money(value);
    }
}
