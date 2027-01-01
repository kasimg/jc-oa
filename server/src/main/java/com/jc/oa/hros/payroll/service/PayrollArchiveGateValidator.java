package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.PayrollEngineErrorCode;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.CalcContext;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 算薪批闸 (红线 I-24 多行规则外置; 2026-11-09 组件化刀; V292 整组封账刀): 含锁定单 SAL-1043 /
 * 事实定稿闸清单 SAL-1113→SAL-1120/1128 (设计档 §五 B 刀定型: 每类事实一条 —— 事实源 / 定稿条件 / 检查;
 * 考勤月报逐人落档闸随 V292 退役, 由计算前置「考勤组×月已封账」批级闸替代; D 刀扩任务量结一条 SAL-1120。
 * 模块联动永远单向: 事实源域定稿 → 薪酬纯投影 → 闸)。
 * 量结闸判据 = 该单快照有 kind 9 超量绩效列 → 其绑定项目下全部未终止任务当月须已点结
 * (base_task_settle (task_id, ym) 行存在), 未点结整批拒并列任务清单。
 * 日报结算闸 (V287, 清单第 3 条) = 批内任一单快照含 kind 16 日报扣款列 → 该月日报结算须已确认
 * (起算月之前跳过), 未确认整批拒 SAL-1128 并列批行名单。
 * 不满足 = 整批拒算, 文案列人名/任务与原因, 超量截断「等 N 人 / 等 N 个任务」。
 * 空批不再拒 (D19: 补建在前, 空批 = 无快照成员, 计算照常走完; confirm/cancel 的空批闸在 validator.requireBatch)。
 */
@Component
@RequiredArgsConstructor
public class PayrollArchiveGateValidator {

    private final PayrollQueryService queryService;
    private final PayrollTaskRefMapper taskRefMapper;
    private final PayrollDailySettleContextQuery settleQuery;

    /** 事实闸函数型 (批行 × 上下文 → 违例整批拒) */
    private interface FactGate {
        void check(List<PayrollMonthlyEntity> rows, CalcContext context);
    }

    /** 定稿闸清单 (顺序即校验序; D 刀量结第 2 条, V287 日报结算第 3 条) */
    private final List<FactGate> factGates = List.of(this::checkTaskSettled,
            this::checkDailyReportSettled);

    /** 批态闸: 含锁定单 SAL-1043 (整批不半算; 空批放行, D19) */
    public void checkCalculable(List<PayrollMonthlyEntity> rows) {
        if (rows.stream().anyMatch(
                r -> r.getStatus() != null && r.getStatus() == PayrollMonthlyStatusEnum.LOCKED.code())) {
            throw PayrollErrorCode.MONTHLY_LOCKED.of();
        }
    }

    /** 事实定稿闸清单: 整批计算前逐条过, 任一违例整批拒 */
    public void checkFacts(List<PayrollMonthlyEntity> rows, CalcContext context) {
        for (FactGate gate : factGates) {
            gate.check(rows, context);
        }
    }

    /**
     * 任务量结闸 (清单第 2 条, D 刀 §6.4): 本批有 kind 9 列 → 其绑定项目下全部未终止任务当月须已点结,
     * 任一未点结整批拒 (SAL-1120, 每项目一段「A项目 10 月量未结：任务…」, 任务清单超限截断)。
     * 已终止任务不进闸 (PayrollTaskRefMapper.openTasks 头注: 无终止日期字段, 终止前月份的量属
     * 任务域收尾纪律, 终止行防历史死任务永久卡组)。
     */
    private void checkTaskSettled(List<PayrollMonthlyEntity> rows, CalcContext context) {
        Set<Long> projectIds = boundOverQtyProjects(rows, context);
        if (projectIds.isEmpty()) {
            return;
        }
        int month = rows.get(0).getStatMonth();
        YearMonth ym = YearMonth.of(rows.get(0).getStatYear(), month);
        Set<Long> settled = new HashSet<>(taskRefMapper.settledTaskIds(ym.toString()));
        LocalDateTime monthEndExclusive = ym.plusMonths(1).atDay(1).atStartOfDay();
        Map<Long, List<String>> unsettledByProject = new LinkedHashMap<>();
        for (PayrollTaskRefMapper.TaskOpenRow task : taskRefMapper.openTasks(monthEndExclusive)) {
            if (projectIds.contains(task.projectId()) && !settled.contains(task.id())) {
                unsettledByProject.computeIfAbsent(task.projectId(), k -> new ArrayList<>())
                        .add(PayrollCalcSupport.taskRefName(task.title(), task.projectName(), task.baseName()));
            }
        }
        if (unsettledByProject.isEmpty()) {
            return;
        }
        List<String> segments = new ArrayList<>();
        for (Map.Entry<Long, List<String>> entry : unsettledByProject.entrySet()) {
            String projectName = OaTexts.text(taskRefMapper.findProjectName(entry.getKey()));
            segments.add(String.format(PayrollEngineConstants.GATE_TASK_SEGMENT, projectName, month,
                    taskListText(entry.getValue())));
        }
        throw PayrollEngineErrorCode.CALC_TASK_NOT_SETTLED.of(
                String.join(PayrollEngineConstants.LIST_SEGMENT_JOIN, segments));
    }

    /**
     * 日报结算闸 (清单第 3 条, V287 D24): 批内任一单快照含 kind 16 列 → 取批月; 早于起算月跳过
     * (不追算); 该月结算非「已确认」整批拒 SAL-1128, 名单 = 批行员工名 (超量截断口径同前)。
     */
    private void checkDailyReportSettled(List<PayrollMonthlyEntity> rows, CalcContext context) {
        if (rows.isEmpty() || rows.stream().noneMatch(PayrollArchiveGateValidator::hasDailyReportColumn)) {
            return;
        }
        YearMonth ym = YearMonth.of(rows.get(0).getStatYear(), rows.get(0).getStatMonth());
        YearMonth start = context.dailySettleStart();
        if (start != null && ym.isBefore(start)) {
            return;
        }
        if (settleQuery.settledConfirmed(context.group().getAttGroupId(), ym)) {
            return;
        }
        Map<Long, String> names = employeeNames();
        List<String> blocked = new ArrayList<>();
        for (PayrollMonthlyEntity row : rows) {
            blocked.add(OaTexts.text(names.get(row.getEmployeeId())));
        }
        throw PayrollEngineErrorCode.CALC_DAILY_SETTLE_UNCONFIRMED.of(listText(blocked));
    }

    /** 本单快照含 kind 16 日报扣款列 */
    private static boolean hasDailyReportColumn(PayrollMonthlyEntity row) {
        return PayrollCalcSupport.readColumns(row.getItemValues()).stream()
                .map(c -> PayrollItemValueKindEnum.ofCode(c.valueKind()))
                .anyMatch(k -> k == PayrollItemValueKindEnum.DAILY_REPORT_DEDUCT);
    }

    /** 本批快照 kind 9 列绑定的项目 id 集 (缺绑定的列跳过 —— 引擎侧另有缺绑定警告兜底) */
    private static Set<Long> boundOverQtyProjects(List<PayrollMonthlyEntity> rows, CalcContext context) {
        Set<Long> ids = new LinkedHashSet<>();
        for (PayrollMonthlyEntity row : rows) {
            for (Column c : PayrollCalcSupport.readColumns(row.getItemValues())) {
                PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(c.valueKind());
                if (kind == PayrollItemValueKindEnum.OVER_QTY) {
                    Long projectId = context.configOf(c.itemId()).projectId();
                    if (projectId != null) {
                        ids.add(projectId);
                    }
                }
            }
        }
        return ids;
    }

    /** 任务清单词面 (任务无独立名段回落空 → 沿用 openTasks 投影的 title; 超 LIST_LIMIT 截断「等 N 个任务」) */
    private static String taskListText(List<String> titles) {
        int limit = PayrollEngineConstants.LIST_LIMIT;
        String head = String.join(PayrollEngineConstants.LIST_JOIN,
                titles.subList(0, Math.min(titles.size(), limit)));
        return titles.size() > limit
                ? String.format(PayrollEngineConstants.GATE_TASK_MORE, head, titles.size()) : head;
    }

    /** 清单文案 (超 LIST_LIMIT 截断「…等 N 人」) */
    private static String listText(List<String> blocked) {
        int limit = PayrollEngineConstants.LIST_LIMIT;
        String head = String.join(PayrollEngineConstants.LIST_JOIN,
                blocked.subList(0, Math.min(blocked.size(), limit)));
        return blocked.size() > limit ? String.format(PayrollEngineConstants.LIST_MORE, head, blocked.size()) : head;
    }

    private Map<Long, String> employeeNames() {
        return queryService.allEmployeeRows().stream().collect(Collectors.toMap(
                PayrollEmployeeRefMapper.EmployeeRow::employeeId, r -> OaTexts.text(r.empName()), (a, b) -> a));
    }
}
