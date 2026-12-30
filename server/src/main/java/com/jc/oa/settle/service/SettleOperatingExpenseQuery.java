package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.expense.ExpenseConstants;
import com.jc.oa.settle.mapper.SettleExpenseRefMapper;
import com.jc.oa.settle.mapper.SettleExpenseRefMapper.ExpenseFactRef;
import com.jc.oa.settle.mapper.SettleExpenseRefMapper.ExpenseReimLinkRef;
import com.jc.oa.settle.mapper.SettleReimRefMapper;
import com.jc.oa.settle.mapper.SettleReimRefMapper.PaidReimRef;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 经营分析费用事实装载与纯聚合 (ticket 08): 直接费用按费用归属月计成本、按实际收付日/金额计现金;
 * 已付款报销按实际付款日计现金, 已被关联费用记录实付的报销不重复计现金;
 * 待归属费用与公司公共费用独立列示, 不进入任何项目成本与项目结余。
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class SettleOperatingExpenseQuery {

    private final SettleExpenseRefMapper expenseRefMapper;
    private final SettleReimRefMapper reimRefMapper;

    /** 一次装载的费用事实 (费用行 + 已付款报销 + 报销关联费用实付关系; 出参非 public 方法守 Map 门禁) */
    static final class Facts {
        private final List<ExpenseFactRef> expenses;
        private final List<PaidReimRef> paidReims;
        private final Map<String, List<ExpenseReimLinkRef>> linksByReim;

        Facts(List<ExpenseFactRef> expenses, List<PaidReimRef> paidReims,
                Map<String, List<ExpenseReimLinkRef>> linksByReim) {
            this.expenses = expenses;
            this.paidReims = paidReims;
            this.linksByReim = linksByReim;
        }

        List<ExpenseFactRef> expenses() {
            return expenses;
        }

        List<PaidReimRef> paidReims() {
            return paidReims;
        }

        Map<String, List<ExpenseReimLinkRef>> linksByReim() {
            return linksByReim;
        }
    }

    /** 待归属/公司公共费用期间集中列示 (金额按归属月, 现金按实际收付日) */
    record PendingPublic(BigDecimal pendingAmount, int pendingCount, BigDecimal pendingCash,
            BigDecimal publicAmount, int publicCount, BigDecimal publicCash) {
    }

    /** 项目实际收付现金 (直接费用 + 报销现金) */
    record ProjectCash(BigDecimal expenseCash, BigDecimal reimCash) {
    }

    Facts load() {
        Map<String, List<ExpenseReimLinkRef>> links = new LinkedHashMap<>();
        for (ExpenseReimLinkRef link : expenseRefMapper.reimLinks()) {
            links.computeIfAbsent(OaTexts.text(link.reimCode()), k -> new ArrayList<>()).add(link);
        }
        return new Facts(expenseRefMapper.allExpenses(), reimRefMapper.paidProjectReims(), links);
    }

    ProjectCash projectCash(Facts facts, Long projectId, SettleOperatingPeriodSupport.PeriodSpec spec) {
        if (projectId == null) {
            return new ProjectCash(BigDecimal.ZERO, BigDecimal.ZERO);
        }
        BigDecimal expense = BigDecimal.ZERO;
        for (ExpenseFactRef row : facts.expenses()) {
            if (isProjectExpensePaid(row, projectId, spec)) {
                expense = expense.add(OaTexts.nvl(row.paidAmount()));
            }
        }
        BigDecimal reim = BigDecimal.ZERO;
        for (PaidReimRef row : facts.paidReims()) {
            if (isCountedReimCash(facts, row, projectId, spec)) {
                reim = reim.add(OaTexts.nvl(row.amount()));
            }
        }
        return new ProjectCash(OaMoneyUtils.cents(expense), OaMoneyUtils.cents(reim));
    }

    /** 项目有现金实付的月份 (项目 id → YYYY-MM 集; 供统计期命中存量项目) */
    Map<Long, Set<String>> projectCashMonths(Facts facts, SettleOperatingPeriodSupport.PeriodSpec spec) {
        Map<Long, Set<String>> out = new LinkedHashMap<>();
        for (ExpenseFactRef row : facts.expenses()) {
            if (row.projectId() != null && isProjectExpensePaid(row, row.projectId(), spec)) {
                out.computeIfAbsent(row.projectId(), k -> new LinkedHashSet<>())
                        .add(SettleOperatingPeriodSupport.monthOf(row.paidOn()));
            }
        }
        for (PaidReimRef row : facts.paidReims()) {
            if (row.projectId() != null && isCountedReimCash(facts, row, row.projectId(), spec)) {
                out.computeIfAbsent(row.projectId(), k -> new LinkedHashSet<>())
                        .add(SettleOperatingPeriodSupport.monthOf(row.paidOn()));
            }
        }
        return out;
    }

    PendingPublic pendingPublic(Facts facts, SettleOperatingPeriodSupport.PeriodSpec spec) {
        BigDecimal pendingAmount = BigDecimal.ZERO;
        int pendingCount = 0;
        BigDecimal pendingCash = BigDecimal.ZERO;
        BigDecimal publicAmount = BigDecimal.ZERO;
        int publicCount = 0;
        BigDecimal publicCash = BigDecimal.ZERO;
        Set<String> months = Set.copyOf(spec.months());
        for (ExpenseFactRef row : facts.expenses()) {
            boolean pending = ExpenseConstants.KIND_PENDING.equals(row.kind());
            boolean publicKind = ExpenseConstants.KIND_PUBLIC.equals(row.kind());
            if (!pending && !publicKind) {
                continue;
            }
            boolean attributed = OaTexts.hasText(row.attributionMonth())
                    && months.contains(row.attributionMonth());
            boolean cash = row.paidOn() != null && row.paidAmount() != null
                    && row.paidAmount().signum() > 0 && SettleOperatingPeriodSupport.within(row.paidOn(), spec);
            if (pending) {
                if (attributed) {
                    pendingAmount = pendingAmount.add(OaTexts.nvl(row.amount()));
                    pendingCount++;
                }
                if (cash) {
                    pendingCash = pendingCash.add(row.paidAmount());
                }
            } else {
                if (attributed) {
                    publicAmount = publicAmount.add(OaTexts.nvl(row.amount()));
                    publicCount++;
                }
                if (cash) {
                    publicCash = publicCash.add(row.paidAmount());
                }
            }
        }
        return new PendingPublic(OaMoneyUtils.cents(pendingAmount), pendingCount,
                OaMoneyUtils.cents(pendingCash), OaMoneyUtils.cents(publicAmount), publicCount,
                OaMoneyUtils.cents(publicCash));
    }

    /** 费用归属月与实付日期涉及的月份 (全周期边界推算) */
    Set<String> touchedMonths(Facts facts) {
        Set<String> out = new LinkedHashSet<>();
        for (ExpenseFactRef row : facts.expenses()) {
            if (OaTexts.hasText(row.attributionMonth())) {
                out.add(row.attributionMonth());
            }
            if (row.paidOn() != null) {
                out.add(SettleOperatingPeriodSupport.monthOf(row.paidOn()));
            }
        }
        for (PaidReimRef row : facts.paidReims()) {
            if (OaTexts.hasText(row.attributionMonth())) {
                out.add(row.attributionMonth());
            }
            if (row.paidOn() != null) {
                out.add(SettleOperatingPeriodSupport.monthOf(row.paidOn()));
            }
        }
        return out;
    }

    private boolean isProjectExpensePaid(ExpenseFactRef row, Long projectId, SettleOperatingPeriodSupport.PeriodSpec spec) {
        return ExpenseConstants.KIND_PROJECT.equals(row.kind())
                && projectId.equals(row.projectId())
                && row.paidOn() != null && row.paidAmount() != null
                && row.paidAmount().signum() > 0
                && SettleOperatingPeriodSupport.within(row.paidOn(), spec);
    }

    /** 报销现金: 未被关联费用记录实付覆盖时才按报销实际付款日计入 (同一笔费用只计一次现金) */
    private boolean isCountedReimCash(Facts facts, PaidReimRef row, Long projectId,
            SettleOperatingPeriodSupport.PeriodSpec spec) {
        if (!projectId.equals(row.projectId()) || row.paidOn() == null
                || !SettleOperatingPeriodSupport.within(row.paidOn(), spec)) {
            return false;
        }
        for (ExpenseReimLinkRef link : facts.linksByReim().getOrDefault(OaTexts.text(row.code()), List.of())) {
            if (link.expensePaidOn() != null && link.expensePaidAmount() != null
                    && link.expensePaidAmount().signum() > 0) {
                return false;
            }
        }
        return true;
    }
}
