package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.AttStatsSnapshot;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.EmpSnapshotRow;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.RuleSnapshot;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.SnapshotData;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.TaskSettleSnapshot;
import com.jc.oa.hros.payroll.entity.BasePerfRuleEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttMonthlyRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.ActiveSettleRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.OperatingPerfTaskRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.PricingDetailRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.TaskDailyRow;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 基地项目绩效快照序列化、依据变更检测与封账冻结纯函数 (V465 ticket 08).
 */
public final class BasePayrollPerfSnapshotSupport {

    private static final String SETTLE_ACTIVE = "ACTIVE";
    private static final String SETTLE_UNSETTLED = "UNSETTLED";

    private BasePayrollPerfSnapshotSupport() {
    }

    /** 抽取当月参与或有正产量的计绩效任务快照 */
    public static List<TaskSettleSnapshot> buildTaskSnapshots(BasePayrollPerfFactsSupport facts) {
        Map<Long, BigDecimal> posQtyByTask = positiveDailySumByTask(facts.rawDailies());
        List<TaskSettleSnapshot> out = new ArrayList<>();
        for (OperatingPerfTaskRow t : facts.tasks()) {
            ActiveSettleRow s = facts.activeSettleFor(t.id());
            BigDecimal posSum = posQtyByTask.getOrDefault(t.id(), BigDecimal.ZERO);
            boolean hasPos = posSum.compareTo(BigDecimal.ZERO) > 0;
            if (s == null && !hasPos) {
                continue;
            }
            PricingDetailRow meta = facts.detailFor(t.pricingDetailId());
            out.add(toTaskSnapshot(t, meta, s, hasPos, posSum));
        }
        return out;
    }

    /** 封账冻结: 只更新每人的应发/个税/实发/状态, 绝不重算绩效或重读实时任务/量结/规则 */
    public static SnapshotData freezeSalaryTotals(SnapshotData saved, List<PayrollMonthlyEntity> rows) {
        Map<Long, PayrollMonthlyEntity> byEmp = new LinkedHashMap<>();
        for (PayrollMonthlyEntity row : rows) {
            byEmp.put(row.getEmployeeId(), row);
        }
        List<EmpSnapshotRow> updated = new ArrayList<>();
        for (EmpSnapshotRow e : saved.employees()) {
            PayrollMonthlyEntity m = byEmp.get(e.employeeId());
            if (m == null) {
                updated.add(e);
                continue;
            }
            updated.add(new EmpSnapshotRow(m.getId(), e.employeeId(), e.empNo(), e.employeeName(),
                    e.attStats(), e.perfAmount(), m.getGrossAmount(), m.getTaxAmount(),
                    m.getNetAmount(), m.getStatus(), e.hasWarning(), e.zeroReasons(), e.details()));
        }
        return new SnapshotData(saved.baseId(), saved.groupId(), saved.attGroupId(), saved.groupName(),
                saved.year(), saved.month(), saved.ym(), saved.tasks(), saved.rules(), updated);
    }

    /** 对比上次算薪快照与实时量结/规则/未结产量, 返回差异原因列表 */
    public static List<String> computeStaleReasons(SnapshotData saved, BasePayrollPerfFactsSupport liveFacts) {
        List<String> reasons = new ArrayList<>();
        List<TaskSettleSnapshot> liveTasks = buildTaskSnapshots(liveFacts);
        diffTasks(saved.tasks(), liveTasks, liveFacts, reasons);
        diffRules(saved.rules(), saved.tasks(), liveTasks, liveFacts, reasons);
        return reasons;
    }

    private static void diffTasks(List<TaskSettleSnapshot> savedTasks, List<TaskSettleSnapshot> liveTasks,
            BasePayrollPerfFactsSupport liveFacts, List<String> reasons) {
        Map<Long, TaskSettleSnapshot> liveById = indexTasks(liveTasks);
        Set<Long> savedIds = new LinkedHashSet<>();
        for (TaskSettleSnapshot st : savedTasks) {
            savedIds.add(st.taskId());
            OperatingPerfTaskRow rawLiveTask = liveFacts.taskFor(st.taskId());
            if (rawLiveTask == null) {
                reasons.add(String.format("任务「%s」已删除或取消计绩效", st.title()));
                continue;
            }
            compareSingleTask(st, liveById.get(st.taskId()), liveFacts, reasons);
        }
        for (TaskSettleSnapshot lt : liveTasks) {
            if (!savedIds.contains(lt.taskId())) {
                reasons.add(String.format("新增计绩效任务「%s」产量或量结记录", lt.title()));
            }
        }
    }

    private static void compareSingleTask(TaskSettleSnapshot st, TaskSettleSnapshot lt,
            BasePayrollPerfFactsSupport liveFacts, List<String> reasons) {
        ActiveSettleRow liveSettle = liveFacts.activeSettleFor(st.taskId());
        if (st.settleId() != null) {
            if (liveSettle == null) {
                reasons.add(String.format("任务「%s」已解锁，当前未量结", st.title()));
            } else if (!Objects.equals(st.settleId(), liveSettle.settleId())
                    || !Objects.equals(st.versionNo(), liveSettle.versionNo())) {
                reasons.add(String.format("任务「%s」量结版本已更新（v%d → v%d）",
                        st.title(), st.versionNo(), liveSettle.versionNo()));
            }
            return;
        }
        if (liveSettle != null) {
            reasons.add(String.format("任务「%s」已完成量结（v%d）", st.title(), liveSettle.versionNo()));
            return;
        }
        BigDecimal livePos = lt == null ? BigDecimal.ZERO : OaTexts.nvl(lt.positiveDailyQtySum());
        if (OaMoneyUtils.cents(st.positiveDailyQtySum()).compareTo(OaMoneyUtils.cents(livePos)) != 0) {
            reasons.add(String.format("未量结任务「%s」日报产量已变更", st.title()));
        }
    }

    private static void diffRules(List<RuleSnapshot> savedRules, List<TaskSettleSnapshot> savedTasks,
            List<TaskSettleSnapshot> liveTasks, BasePayrollPerfFactsSupport liveFacts, List<String> reasons) {
        Map<Long, RuleSnapshot> savedMap = new LinkedHashMap<>();
        for (RuleSnapshot r : savedRules) {
            savedMap.put(r.pricingDetailId(), r);
        }
        for (RuleSnapshot sr : savedRules) {
            RuleSnapshot lr = liveFacts.ruleFor(sr.pricingDetailId());
            String label = detailLabelOf(sr.pricingDetailId(), liveFacts);
            if (lr == null) {
                reasons.add(String.format("绩效规则「%s」已删除", label));
            } else if (!sameRule(sr, lr)) {
                reasons.add(String.format("绩效规则「%s」已变更（v%d → v%d）", label, sr.version(), lr.version()));
            }
        }
        Set<Long> usedDetails = collectUsedDetailIds(savedTasks, liveTasks);
        for (Long detailId : usedDetails) {
            if (!savedMap.containsKey(detailId) && liveFacts.ruleFor(detailId) != null) {
                reasons.add(String.format("新增绩效规则「%s」", detailLabelOf(detailId, liveFacts)));
            }
        }
    }

    private static boolean sameRule(RuleSnapshot a, RuleSnapshot b) {
        return Objects.equals(a.ruleId(), b.ruleId())
                && Objects.equals(a.version(), b.version())
                && Objects.equals(a.cycleType(), b.cycleType())
                && sameDecimal(a.floorQty(), b.floorQty())
                && sameDecimal(a.basePerf(), b.basePerf())
                && sameDecimal(a.overUnitPrice(), b.overUnitPrice());
    }

    private static boolean sameDecimal(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.compareTo(b) == 0;
    }

    private static Set<Long> collectUsedDetailIds(List<TaskSettleSnapshot> savedTasks,
            List<TaskSettleSnapshot> liveTasks) {
        Set<Long> ids = new LinkedHashSet<>();
        savedTasks.stream().map(TaskSettleSnapshot::pricingDetailId).filter(Objects::nonNull).forEach(ids::add);
        liveTasks.stream().map(TaskSettleSnapshot::pricingDetailId).filter(Objects::nonNull).forEach(ids::add);
        return ids;
    }

    private static String detailLabelOf(Long detailId, BasePayrollPerfFactsSupport liveFacts) {
        PricingDetailRow row = liveFacts.detailFor(detailId);
        if (row == null) {
            return "#" + detailId;
        }
        return BasePayrollPerfCalcSupport.detailLabel(row.projectName(), row.dataType());
    }

    private static Map<Long, TaskSettleSnapshot> indexTasks(List<TaskSettleSnapshot> list) {
        Map<Long, TaskSettleSnapshot> out = new LinkedHashMap<>();
        for (TaskSettleSnapshot t : list) {
            out.put(t.taskId(), t);
        }
        return out;
    }

    private static Map<Long, BigDecimal> positiveDailySumByTask(List<TaskDailyRow> dailies) {
        Map<Long, BigDecimal> out = new LinkedHashMap<>();
        for (TaskDailyRow d : dailies) {
            BigDecimal q = OaTexts.nvl(d.qty());
            if (q.compareTo(BigDecimal.ZERO) > 0) {
                out.merge(d.taskId(), q, BigDecimal::add);
            }
        }
        return out;
    }

    private static TaskSettleSnapshot toTaskSnapshot(OperatingPerfTaskRow t, PricingDetailRow meta,
            ActiveSettleRow s, boolean hasPos, BigDecimal posSum) {
        String title = OaTexts.hasText(t.title()) ? OaTexts.text(t.title())
                : BasePayrollPerfCalcSupport.detailLabel(t.projectName(), t.dataType());
        String stage = meta != null ? OaTexts.text(meta.stage()) : OaTexts.text(t.stage());
        String dataType = meta != null ? OaTexts.text(meta.dataType()) : OaTexts.text(t.dataType());
        String unit = meta != null ? OaTexts.text(meta.unit()) : OaTexts.text(t.unit());
        if (s == null) {
            return new TaskSettleSnapshot(t.id(), title, t.projectId(), OaTexts.text(t.projectCode()),
                    OaTexts.text(t.projectName()), t.pricingDetailId(), stage, dataType, unit,
                    null, null, SETTLE_UNSETTLED, OaConstants.EMPTY, OaConstants.EMPTY,
                    BigDecimal.ZERO, hasPos, posSum);
        }
        return new TaskSettleSnapshot(t.id(), title, t.projectId(), OaTexts.text(t.projectCode()),
                OaTexts.text(t.projectName()), t.pricingDetailId(), stage, dataType, unit,
                s.settleId(), s.versionNo(), SETTLE_ACTIVE, formatDt(s.settledAt()),
                OaTexts.text(s.settledName()), OaTexts.nvl(s.totalQty()), hasPos, posSum);
    }

    public static AttStatsSnapshot toAttStats(AttMonthlyRow att) {
        if (att == null) {
            return new AttStatsSnapshot(BigDecimal.ZERO, 0, 0, 0, 0, 0, BigDecimal.ZERO, 0);
        }
        return new AttStatsSnapshot(att.attendDays(), att.shouldDays(), att.lateCount(),
                att.earlyCount(), att.missCardCount(), att.absentDays(), att.leaveDays(), att.confirmStatus());
    }

    public static RuleSnapshot toRuleSnapshot(BasePerfRuleEntity r) {
        return new RuleSnapshot(r.getId(), r.getPricingDetailId(), r.getCycleType(),
                r.getFloorQty(), r.getBasePerf(), r.getOverUnitPrice(),
                r.getVersion(), formatDt(r.getUpdatedAt()));
    }

    public static String formatDt(java.time.LocalDateTime dt) {
        return dt == null ? OaConstants.EMPTY : dt.format(OaTime.DATE_TIME);
    }
}
