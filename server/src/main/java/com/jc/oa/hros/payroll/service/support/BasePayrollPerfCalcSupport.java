package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.DailyDetailRow;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.DailyTaskItem;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.DetailPerfResult;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.RuleSnapshot;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.UnsettledTaskItem;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.ZeroReason;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.ActiveSettleRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.OperatingPerfTaskRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.PricingDetailRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.SettleDailyRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.TaskDailyRow;
import com.jc.oa.hros.payroll.service.BasePerfRuleValidator;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Breakdown;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 基地项目绩效计算纯函数与数据结构 (V465 ticket 08):
 * 按「基地 × 员工 × 执行计价明细 × 周期」合并已量结且 calc_perf=true 任务的原始产量 n:
 * n = 0 -> 0; 0 < n <= t -> b; n > t -> b + (n - t) * x;
 * DAILY 逐日全精度计算后汇总再 OaMoneyUtils.cents(); MONTHLY 全月合并算一次再 OaMoneyUtils.cents().
 */
public final class BasePayrollPerfCalcSupport {

    public static final String ZERO_MISSING_RULE = "MISSING_RULE";
    public static final String ZERO_TASK_UNSETTLED = "TASK_UNSETTLED";
    public static final String CYCLE_DAILY_TEXT = "按日";
    public static final String CYCLE_MONTHLY_TEXT = "按月";
    private static final String EMPTY_BASIS = "当月无计绩效产量（按 0 计）";

    private BasePayrollPerfCalcSupport() {
    }

    public record EmpPerfResult(long employeeId, BigDecimal perfAmount, String basis, String warning,
            List<Breakdown> breakdowns, List<ZeroReason> zeroReasons, List<DetailPerfResult> details) {
    }

    /** 分段绩效公式 (全精度, 舍入在明细月汇总节点统一执行) */
    public static BigDecimal applyFormula(BigDecimal qty, BigDecimal floorQty,
            BigDecimal basePerf, BigDecimal overUnitPrice) {
        BigDecimal n = OaTexts.nvl(qty);
        if (n.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal t = OaTexts.nvl(floorQty);
        BigDecimal b = OaTexts.nvl(basePerf);
        if (n.compareTo(t) <= 0) {
            return b;
        }
        return b.add(OaMoneyUtils.mul(n.subtract(t), OaTexts.nvl(overUnitPrice)));
    }

    /** 计算单名员工当月基地项目绩效与依据 */
    public static EmpPerfResult computeEmployee(long employeeId, BasePayrollPerfFactsSupport facts) {
        if (facts == null) {
            return new EmpPerfResult(employeeId, BigDecimal.ZERO, EMPTY_BASIS, null, List.of(), List.of(), List.of());
        }
        EmpPerfResult cached = facts.cached(employeeId);
        if (cached != null) {
            return cached;
        }
        Map<Long, Map<LocalDate, List<SettleDailyRow>>> settledByDetail = groupSettled(employeeId, facts.settleDailies());
        Map<Long, Map<Long, BigDecimal>> unsettledByDetail = groupUnsettled(employeeId, facts);
        Set<Long> detailIds = new LinkedHashSet<>(settledByDetail.keySet());
        detailIds.addAll(unsettledByDetail.keySet());
        List<Long> sortedIds = detailIds.stream().sorted().toList();

        EmpPerfResult result = assembleEmpResult(employeeId, sortedIds, settledByDetail, unsettledByDetail, facts);
        facts.putCache(employeeId, result);
        return result;
    }

    private static EmpPerfResult assembleEmpResult(long employeeId, List<Long> detailIds,
            Map<Long, Map<LocalDate, List<SettleDailyRow>>> settledByDetail,
            Map<Long, Map<Long, BigDecimal>> unsettledByDetail, BasePayrollPerfFactsSupport facts) {
        if (detailIds.isEmpty()) {
            return new EmpPerfResult(employeeId, BigDecimal.ZERO, EMPTY_BASIS, null, List.of(), List.of(), List.of());
        }
        List<DetailPerfResult> details = new ArrayList<>();
        List<Breakdown> breakdowns = new ArrayList<>();
        List<ZeroReason> allZeros = new ArrayList<>();
        List<String> basisLines = new ArrayList<>();
        BigDecimal totalPerf = BigDecimal.ZERO;
        for (Long detailId : detailIds) {
            DetailPerfResult d = computeDetail(detailId,
                    settledByDetail.getOrDefault(detailId, Map.of()),
                    unsettledByDetail.getOrDefault(detailId, Map.of()), facts);
            details.add(d);
            allZeros.addAll(d.zeroReasons());
            totalPerf = totalPerf.add(d.perfAmount());
            breakdowns.add(Breakdown.basePerf(detailId, detailLabel(d.projectName(), d.dataType()),
                    OaTexts.text(d.unit()), d.settledMonthlyQty(), d.overUnitPrice(), d.basePerf(), d.perfAmount()));
            basisLines.add(formatDetailBasis(d));
        }
        String warning = allZeros.isEmpty() ? null
                : allZeros.stream().map(ZeroReason::message).distinct()
                        .reduce((a, b) -> a + PayrollEngineConstants.LIST_SEGMENT_JOIN + b).orElse(null);
        return new EmpPerfResult(employeeId, OaMoneyUtils.cents(totalPerf),
                String.join(PayrollEngineConstants.LIST_SEGMENT_JOIN, basisLines),
                warning, breakdowns, allZeros, details);
    }

    private static DetailPerfResult computeDetail(Long detailId,
            Map<LocalDate, List<SettleDailyRow>> byDate,
            Map<Long, BigDecimal> unsettledTasksMap, BasePayrollPerfFactsSupport facts) {
        PricingDetailRow meta = facts.detailFor(detailId);
        RuleSnapshot rule = facts.ruleFor(detailId);
        String label = detailLabel(meta == null ? OaConstants.EMPTY : meta.projectName(),
                meta == null ? OaConstants.EMPTY : meta.dataType());
        boolean dailyMode = rule != null && BasePerfRuleValidator.CYCLE_DAILY.equals(rule.cycleType());

        List<DailyDetailRow> dailyRows = new ArrayList<>();
        BigDecimal settledMonthQty = BigDecimal.ZERO;
        BigDecimal rawPerfSum = BigDecimal.ZERO;
        for (var entry : new TreeMap<>(byDate).entrySet()) {
            DailyDetailRow dayRow = buildDayRow(entry.getKey(), entry.getValue(), rule, dailyMode, facts);
            dailyRows.add(dayRow);
            settledMonthQty = settledMonthQty.add(dayRow.mergedQty());
            if (dayRow.dailyPerf() != null) {
                rawPerfSum = rawPerfSum.add(dayRow.dailyPerf());
            }
        }
        List<UnsettledTaskItem> unsettledItems = buildUnsettledItems(unsettledTasksMap, facts);
        BigDecimal unsettledMonthQty = unsettledItems.stream()
                .map(UnsettledTaskItem::qty).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<ZeroReason> zeroReasons = collectZeroReasons(detailId, label, rule,
                settledMonthQty, unsettledItems);
        BigDecimal detailPerf = calcDetailPerf(rule, dailyMode, settledMonthQty, rawPerfSum);
        return toDetailResult(detailId, meta, rule, settledMonthQty, unsettledMonthQty,
                detailPerf, zeroReasons, dailyRows, unsettledItems);
    }

    private static DailyDetailRow buildDayRow(LocalDate date, List<SettleDailyRow> rows,
            RuleSnapshot rule, boolean dailyMode, BasePayrollPerfFactsSupport facts) {
        BigDecimal merged = BigDecimal.ZERO;
        List<DailyTaskItem> items = new ArrayList<>();
        for (SettleDailyRow r : rows) {
            BigDecimal q = OaTexts.nvl(r.qty());
            merged = merged.add(q);
            OperatingPerfTaskRow task = facts.taskFor(r.taskId());
            ActiveSettleRow settle = facts.activeSettleFor(r.taskId());
            items.add(new DailyTaskItem(r.taskId(), taskTitle(task, r.taskId()),
                    r.settleId(), settle == null ? null : settle.versionNo(), q));
        }
        BigDecimal dailyPerf = rule != null && dailyMode
                ? applyFormula(merged, rule.floorQty(), rule.basePerf(), rule.overUnitPrice()) : null;
        return new DailyDetailRow(date.format(com.jc.oa.common.base.OaTime.DATE), merged, dailyPerf, items);
    }

    private static List<UnsettledTaskItem> buildUnsettledItems(Map<Long, BigDecimal> unsettledTasksMap,
            BasePayrollPerfFactsSupport facts) {
        List<UnsettledTaskItem> out = new ArrayList<>();
        for (var e : new TreeMap<>(unsettledTasksMap).entrySet()) {
            OperatingPerfTaskRow task = facts.taskFor(e.getKey());
            out.add(new UnsettledTaskItem(e.getKey(), taskTitle(task, e.getKey()), "UNSETTLED", e.getValue()));
        }
        return out;
    }

    private static List<ZeroReason> collectZeroReasons(Long detailId, String label, RuleSnapshot rule,
            BigDecimal settledMonthQty, List<UnsettledTaskItem> unsettledItems) {
        List<ZeroReason> out = new ArrayList<>();
        for (UnsettledTaskItem u : unsettledItems) {
            out.add(new ZeroReason(ZERO_TASK_UNSETTLED, detailId, label, u.taskId(), u.taskTitle(), u.qty(),
                    String.format("任务「%s」有产量(%s)未量结，该部分暂按 0 计",
                            u.taskTitle(), OaMoneyUtils.decText(u.qty()))));
        }
        if (rule == null && (settledMonthQty.signum() > 0 || !unsettledItems.isEmpty())) {
            out.add(new ZeroReason(ZERO_MISSING_RULE, detailId, label, null, null, null,
                    String.format("明细「%s」未配置绩效规则，暂按 0 计", label)));
        }
        return out;
    }

    private static BigDecimal calcDetailPerf(RuleSnapshot rule, boolean dailyMode,
            BigDecimal settledMonthQty, BigDecimal rawPerfSum) {
        if (rule == null || settledMonthQty.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        if (dailyMode) {
            return OaMoneyUtils.cents(rawPerfSum);
        }
        return OaMoneyUtils.cents(applyFormula(settledMonthQty, rule.floorQty(), rule.basePerf(),
                rule.overUnitPrice()));
    }

    private static DetailPerfResult toDetailResult(Long detailId, PricingDetailRow metaRow, RuleSnapshot ruleRow,
            BigDecimal settledMonthQty, BigDecimal unsettledMonthQty, BigDecimal detailPerf,
            List<ZeroReason> zeroReasons, List<DailyDetailRow> dailyRows,
            List<UnsettledTaskItem> unsettledItems) {
        PricingDetailRow meta = metaRow != null ? metaRow : new PricingDetailRow(detailId, 0L,
                OaConstants.EMPTY, OaConstants.EMPTY, OaConstants.EMPTY, OaConstants.EMPTY,
                OaConstants.EMPTY, OaConstants.EMPTY, false, null);
        RuleSnapshot rule = ruleRow != null ? ruleRow
                : new RuleSnapshot(null, detailId, null, null, null, null, null, OaConstants.EMPTY);
        return new DetailPerfResult(
                detailId, metaRow == null ? null : meta.projectId(),
                OaTexts.text(meta.projectCode()), OaTexts.text(meta.projectName()),
                OaTexts.text(meta.stage()), OaTexts.text(meta.dataType()), OaTexts.text(meta.unit()),
                rule.ruleId(), rule.version(), rule.cycleType(), rule.floorQty(), rule.basePerf(),
                rule.overUnitPrice(), settledMonthQty, unsettledMonthQty, detailPerf,
                zeroReasons, dailyRows, unsettledItems);
    }

    private static Map<Long, Map<LocalDate, List<SettleDailyRow>>> groupSettled(long employeeId,
            List<SettleDailyRow> rows) {
        Map<Long, Map<LocalDate, List<SettleDailyRow>>> out = new LinkedHashMap<>();
        for (SettleDailyRow r : rows) {
            if (r.empId() != employeeId || r.pricingDetailId() == null || r.reportDate() == null) {
                continue;
            }
            out.computeIfAbsent(r.pricingDetailId(), k -> new LinkedHashMap<>())
                    .computeIfAbsent(r.reportDate(), k -> new ArrayList<>())
                    .add(r);
        }
        return out;
    }

    private static Map<Long, Map<Long, BigDecimal>> groupUnsettled(long employeeId,
            BasePayrollPerfFactsSupport facts) {
        Map<Long, Map<Long, BigDecimal>> out = new LinkedHashMap<>();
        for (TaskDailyRow r : facts.rawDailies()) {
            if (r.empId() != employeeId || r.pricingDetailId() == null
                    || facts.activeSettleFor(r.taskId()) != null) {
                continue;
            }
            BigDecimal q = OaTexts.nvl(r.qty());
            if (q.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            out.computeIfAbsent(r.pricingDetailId(), k -> new LinkedHashMap<>())
                    .merge(r.taskId(), q, BigDecimal::add);
        }
        return out;
    }

    public static String detailLabel(String projectName, String dataType) {
        String p = OaTexts.text(projectName);
        String d = OaTexts.text(dataType);
        if (OaTexts.hasText(p) && OaTexts.hasText(d)) {
            return p + " · " + d;
        }
        return OaTexts.hasText(d) ? d : p;
    }

    private static String taskTitle(OperatingPerfTaskRow task, long taskId) {
        if (task == null) {
            return "#" + taskId;
        }
        return OaTexts.hasText(task.title()) ? OaTexts.text(task.title())
                : detailLabel(task.projectName(), task.dataType());
    }

    private static String formatDetailBasis(DetailPerfResult d) {
        String head = detailLabel(d.projectName(), d.dataType()) + OaTexts.text(d.unit());
        String settledStr = OaMoneyUtils.decText(d.settledMonthlyQty());
        if (d.ruleId() == null) {
            return head + "：缺绩效规则，暂按 0 计（已结量 " + settledStr + "）";
        }
        String cyc = BasePerfRuleValidator.CYCLE_DAILY.equals(d.cycleType())
                ? CYCLE_DAILY_TEXT : CYCLE_MONTHLY_TEXT;
        return String.format("%s：已结%s → %s元（%s，保底%s，基础%s，超额%s）",
                head, settledStr, OaMoneyUtils.moneyText(d.perfAmount()), cyc,
                OaMoneyUtils.decText(d.floorQty()), OaMoneyUtils.decText(d.basePerf()),
                OaMoneyUtils.decText(d.overUnitPrice()));
    }
}
