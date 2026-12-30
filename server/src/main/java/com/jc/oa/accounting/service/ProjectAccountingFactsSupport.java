package com.jc.oa.accounting.service;

import com.jc.oa.accounting.entity.AccountingConfirmEntity;
import com.jc.oa.accounting.entity.ForecastAdjustmentEntity;
import com.jc.oa.accounting.entity.ForecastOriginalEntity;
import com.jc.oa.accounting.mapper.AccountingExpenseRefMapper.ProjectExpenseRef;
import com.jc.oa.accounting.mapper.AccountingInternalSettleRefMapper.InternalSettleRef;
import com.jc.oa.accounting.mapper.AccountingProjectRefMapper.ProjectRef;
import com.jc.oa.accounting.mapper.AccountingReimRefMapper.ApprovedReimRef;
import com.jc.oa.accounting.mapper.AccountingSettleRefMapper.CustomerSettleRef;
import com.jc.oa.accounting.mapper.AccountingSettleRefMapper.SettledApplyRef;
import com.jc.oa.accounting.mapping.ProjectForecastMapping;
import com.jc.oa.accounting.service.ProjectAccountingResult.AdjustmentRow;
import com.jc.oa.accounting.service.ProjectAccountingResult.ConfirmRow;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 项目经营核算事实归集与派生值纯函数 (已确认收支/预估原值/调整历史/缺失月份/结果判定):
 * 金额入账节点 HALF_UP 到分; 未知与缺失不用零补齐, 未结算不按零元判亏损。
 */
final class ProjectAccountingFactsSupport {

    private static final int WORK_ENDED_MIN_STATUS = 2;

    private ProjectAccountingFactsSupport() {
    }

    record RevFacts(BigDecimal confirmed, boolean settled, Set<String> months) {
    }

    record SupplierFacts(BigDecimal total, boolean hasSettledApply, Set<String> months) {
    }

    record OtherFacts(BigDecimal total, boolean hasFact, Set<String> months) {
    }

    record InternalBaseFacts(BigDecimal total, boolean hasFact, Set<String> months) {
    }

    record OriginalFacts(boolean known, BigDecimal amount, String basis, String by, String at) {
    }

    record RemainingFacts(boolean known, BigDecimal amount, String basis, String by, String at) {
    }

    record Latest(boolean revKnown, BigDecimal rev, boolean revDevKnown, BigDecimal revDev,
            boolean expKnown, BigDecimal exp, boolean expDevKnown, BigDecimal expDev,
            boolean expectedKnown, BigDecimal expected) {
    }

    record Outcome(String resultState, boolean confirmedBalanceKnown,
            BigDecimal confirmedBalance) {
    }

    static boolean workEnded(ProjectRef project) {
        return project.status() != null && project.status() >= WORK_ENDED_MIN_STATUS;
    }

    static RevFacts revFacts(List<CustomerSettleRef> rows) {
        BigDecimal total = BigDecimal.ZERO;
        Set<String> months = new LinkedHashSet<>();
        for (CustomerSettleRef row : rows) {
            total = total.add(OaTexts.nvl(row.amountTotal()));
            String month = OaTexts.trim(row.period());
            if (OaTexts.hasText(month)) {
                months.add(month);
            }
        }
        return new RevFacts(OaMoneyUtils.cents(total), !rows.isEmpty(), months);
    }

    static SupplierFacts supplierFacts(List<SettledApplyRef> rows) {
        Map<Long, BigDecimal> lineTotals = new LinkedHashMap<>();
        Map<Long, BigDecimal> headers = new LinkedHashMap<>();
        Map<Long, String> periods = new LinkedHashMap<>();
        Set<Long> hasLines = new LinkedHashSet<>();
        for (SettledApplyRef row : rows) {
            Long id = row.applyId();
            lineTotals.putIfAbsent(id, BigDecimal.ZERO);
            headers.putIfAbsent(id, OaTexts.nvl(row.applyAmountTotal()));
            periods.putIfAbsent(id, OaTexts.trim(row.period()));
            if (hasLine(row)) {
                lineTotals.merge(id, lineFinal(row), BigDecimal::add);
                hasLines.add(id);
            }
        }
        BigDecimal total = BigDecimal.ZERO;
        Set<String> months = new LinkedHashSet<>();
        for (Map.Entry<Long, BigDecimal> entry : lineTotals.entrySet()) {
            BigDecimal amount = OaMoneyUtils.cents(hasLines.contains(entry.getKey())
                    ? entry.getValue() : headers.getOrDefault(entry.getKey(), BigDecimal.ZERO));
            total = total.add(amount);
            String month = periods.getOrDefault(entry.getKey(), "");
            if (amount.signum() != 0 && OaTexts.hasText(month)) {
                months.add(month);
            }
        }
        return new SupplierFacts(OaMoneyUtils.cents(total), !lineTotals.isEmpty(), months);
    }

    private static boolean hasLine(SettledApplyRef row) {
        return row.finalAmount() != null || row.amount() != null || row.coef() != null
                || row.bonus() != null;
    }

    private static BigDecimal lineFinal(SettledApplyRef row) {
        if (row.finalAmount() != null) {
            return OaMoneyUtils.cents(row.finalAmount());
        }
        BigDecimal scaled = OaMoneyUtils.supplierScaled(OaTexts.nvl(row.amount()), row.coef());
        return OaMoneyUtils.lineFinal(scaled, row.bonus());
    }

    static OtherFacts otherFacts(List<ApprovedReimRef> reims, List<ProjectExpenseRef> expenses,
            Set<String> linkedReims) {
        BigDecimal total = BigDecimal.ZERO;
        Set<String> months = new LinkedHashSet<>();
        boolean hasFact = false;
        for (ApprovedReimRef reim : reims) {
            hasFact = true;
            if (!linkedReims.contains(OaTexts.text(reim.code()))) {
                total = total.add(addMonth(months, reim.attributionMonth(), reim.amount()));
            }
        }
        for (ProjectExpenseRef expense : expenses) {
            hasFact = true;
            total = total.add(addMonth(months, expense.attributionMonth(), expense.amount()));
        }
        return new OtherFacts(OaMoneyUtils.cents(total), hasFact, months);
    }

    static InternalBaseFacts internalBaseFacts(List<InternalSettleRef> rows) {
        BigDecimal total = BigDecimal.ZERO;
        Set<String> months = new LinkedHashSet<>();
        boolean hasFact = false;
        for (InternalSettleRef row : rows) {
            hasFact = true;
            BigDecimal amount = OaMoneyUtils.cents(row.amountTotal());
            total = OaMoneyUtils.sum(total, amount);
            String month = OaTexts.trim(row.attributionMonth());
            if (OaTexts.hasText(month) && amount.signum() != 0) {
                months.add(month);
            }
        }
        return new InternalBaseFacts(OaMoneyUtils.cents(total), hasFact, months);
    }

    private static BigDecimal addMonth(Set<String> months, String rawMonth, BigDecimal rawAmount) {
        String month = OaTexts.trim(rawMonth);
        BigDecimal amount = OaMoneyUtils.cents(OaTexts.nvl(rawAmount));
        if (!OaTexts.hasText(month)) {
            return BigDecimal.ZERO;
        }
        if (amount.signum() != 0) {
            months.add(month);
        }
        return amount;
    }

    static OriginalFacts originalFacts(List<ForecastOriginalEntity> rows, String kind) {
        for (ForecastOriginalEntity row : rows) {
            if (kind.equals(row.getKind())) {
                boolean known = !Boolean.TRUE.equals(row.getUnknown()) && row.getAmount() != null;
                return new OriginalFacts(known, known ? OaMoneyUtils.cents(row.getAmount()) : null,
                        OaTexts.text(row.getBasis()), OaTexts.text(row.getOperatorName()),
                        ProjectForecastMapping.dateTime(row.getCreatedAt()));
            }
        }
        return new OriginalFacts(false, null, "", "", "");
    }

    static RemainingFacts remainingFacts(List<ForecastAdjustmentEntity> rows, String kind) {
        ForecastAdjustmentEntity last = null;
        for (ForecastAdjustmentEntity row : rows) {
            if (kind.equals(row.getKind())) {
                last = row;
            }
        }
        if (last == null) {
            return new RemainingFacts(false, null, "", "", "");
        }
        boolean known = !Boolean.TRUE.equals(last.getUnknown()) && last.getAmount() != null;
        return new RemainingFacts(known, known ? OaMoneyUtils.cents(last.getAmount()) : null,
                OaTexts.text(last.getBasis()), OaTexts.text(last.getOperatorName()),
                ProjectForecastMapping.dateTime(last.getCreatedAt()));
    }

    static Set<String> missingMonths(Set<String> settlementMonths, Set<String> supplierMonths,
            Set<String> otherMonths, Set<String> internalBaseMonths) {
        Set<String> cost = new LinkedHashSet<>();
        cost.addAll(supplierMonths);
        cost.addAll(otherMonths);
        cost.addAll(internalBaseMonths);
        cost.removeAll(settlementMonths);
        List<String> sorted = new ArrayList<>(cost);
        sorted.sort(String::compareTo);
        return new LinkedHashSet<>(sorted);
    }

    static Latest latest(RevFacts rev, OriginalFacts revOrig, RemainingFacts revRem,
            OriginalFacts expOrig, RemainingFacts expRem, BigDecimal knownCost) {
        boolean revKnown = rev.settled() && revRem.known();
        BigDecimal revLatest = revKnown ? OaMoneyUtils.cents(rev.confirmed().add(revRem.amount())) : null;
        boolean revDevKnown = revOrig.known() && revKnown;
        BigDecimal revDev = revDevKnown ? OaMoneyUtils.cents(revLatest.subtract(revOrig.amount())) : null;
        boolean expKnown = expRem.known();
        BigDecimal expLatest = expKnown ? OaMoneyUtils.cents(knownCost.add(expRem.amount())) : null;
        boolean expDevKnown = expOrig.known() && expKnown;
        BigDecimal expDev = expDevKnown ? OaMoneyUtils.cents(expLatest.subtract(expOrig.amount())) : null;
        boolean expectedKnown = revKnown && expKnown;
        BigDecimal expected = expectedKnown ? OaMoneyUtils.cents(revLatest.subtract(expLatest)) : null;
        return new Latest(revKnown, revLatest, revDevKnown, revDev, expKnown, expLatest, expDevKnown,
                expDev, expectedKnown, expected);
    }

    static Outcome outcome(RevFacts rev, BigDecimal knownCost, boolean settlementMissing,
            boolean expComplete) {
        if (settlementMissing) {
            return new Outcome(com.jc.oa.accounting.ProjectAccountingConstants.RESULT_SETTLEMENT_MISSING,
                    false, null);
        }
        if (!rev.settled() || !expComplete) {
            return new Outcome(com.jc.oa.accounting.ProjectAccountingConstants.RESULT_PENDING,
                    false, null);
        }
        BigDecimal diff = OaMoneyUtils.cents(rev.confirmed().subtract(knownCost));
        String state = diff.signum() > 0 ? com.jc.oa.accounting.ProjectAccountingConstants.RESULT_PROFIT
                : diff.signum() < 0 ? com.jc.oa.accounting.ProjectAccountingConstants.RESULT_LOSS
                : com.jc.oa.accounting.ProjectAccountingConstants.RESULT_EVEN;
        return new Outcome(state, true, diff);
    }

    static List<AdjustmentRow> adjustments(List<ForecastAdjustmentEntity> rows, String kind) {
        List<AdjustmentRow> out = new ArrayList<>();
        for (ForecastAdjustmentEntity row : rows) {
            if (!kind.equals(row.getKind())) {
                continue;
            }
            boolean unknown = Boolean.TRUE.equals(row.getUnknown());
            BigDecimal amount = unknown || row.getAmount() == null ? null
                    : OaMoneyUtils.cents(row.getAmount());
            out.add(new AdjustmentRow(row.getId() == null ? "" : String.valueOf(row.getId()),
                    ProjectForecastMapping.money(amount), unknown, OaTexts.text(row.getBasis()),
                    OaTexts.text(row.getOperatorName()),
                    ProjectForecastMapping.dateTime(row.getCreatedAt())));
        }
        return out;
    }

    static List<ConfirmRow> confirmRows(List<AccountingConfirmEntity> rows) {
        List<ConfirmRow> out = new ArrayList<>();
        for (AccountingConfirmEntity row : rows) {
            out.add(new ConfirmRow(OaTexts.text(row.getItem()), OaTexts.text(row.getBasis()),
                    OaTexts.text(row.getOperatorName()),
                    ProjectForecastMapping.dateTime(row.getCreatedAt())));
        }
        return out;
    }

    static boolean hasConfirm(List<AccountingConfirmEntity> rows, String item) {
        for (AccountingConfirmEntity row : rows) {
            if (item.equals(row.getItem())) {
                return true;
            }
        }
        return false;
    }
}
