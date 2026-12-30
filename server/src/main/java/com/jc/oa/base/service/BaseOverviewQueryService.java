package com.jc.oa.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.entity.BaseTaskDailyEntity;
import com.jc.oa.base.entity.BaseTaskEntity;
import com.jc.oa.base.entity.BaseTaskMemberEntity;
import com.jc.oa.base.entity.BaseTaskSettleEntity;
import com.jc.oa.base.mapper.BaseAttendanceRefMapper;
import com.jc.oa.base.mapper.BaseTaskDailyLogMapper;
import com.jc.oa.base.mapper.BaseTaskDailyMapper;
import com.jc.oa.base.mapper.BaseTaskMapper;
import com.jc.oa.base.mapper.BaseTaskMemberMapper;
import com.jc.oa.base.mapper.BaseTaskRefMapper;
import com.jc.oa.base.mapper.BaseTaskSettleMapper;
import com.jc.oa.base.mapping.BaseMapping;
import com.jc.oa.base.service.support.BaseAccessValidator;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 填报总览 + 点结对账读服务 (V238 定案 8/9/20; 权限 = 任务 leader 闸 requireTaskLeader,
 * admin 全量; 读端点经 ReadGate 过键闸)。口径:
 * 缺填 = 区间 ∩ 成员在册区间 ∩ ≤ 今天 − 已报日; 修改次数 = daily_log 计数;
 * 超量折算 = Σ max(0, 当日量 − 当前 floorQty) 现算 (= 点结时刻语义, foldRows 同口径);
 * 考勤对照 = hros_att_monthly.attend_days 投影 (查无月报行 = 未落档, 显式 null)。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BaseOverviewQueryService {

    private final BaseTaskMapper taskMapper;
    private final BaseTaskMemberMapper memberMapper;
    private final BaseTaskDailyMapper dailyMapper;
    private final BaseTaskSettleMapper settleMapper;
    private final BaseTaskDailyLogMapper dailyLogMapper;
    private final BaseAttendanceRefMapper attendanceRefMapper;
    private final BaseTaskRefMapper taskRefMapper;
    private final BaseAccessValidator access;
    private final BaseTaskValidator validator;

    /** 对账装配 (组级头 + 人行集; controller 展开为 ReadGate 壳) */
    public record ReconData(BaseMapping.BaseTaskRowView task, String ym, boolean settled,
            BigDecimal floorQty, List<BaseMapping.BaseReconMemberView> rows) {
    }

    /** 填报总览 (taskId 空 = 本人 leader 全部任务 / admin 全部; kw 成员姓名模糊; 区间空 = 当月) */
    public List<BaseMapping.BaseOverviewGroupView> overview(Long taskId, String kw,
            LocalDate from, LocalDate to) {
        LocalDate dayFrom = from == null ? YearMonth.from(OaTime.today()).atDay(1) : from;
        LocalDate dayTo = to == null ? YearMonth.from(OaTime.today()).atEndOfMonth() : to;
        List<BaseTaskRefMapper.TaskListRow> tasks = visibleTasks(taskId);
        if (tasks.isEmpty()) {
            return List.of();
        }
        Map<String, Long> edits = editCountsOf(taskIdsCsv(tasks), dayFrom, dayTo);
        Set<String> settled = settledKeysOf(taskIdsCsv(tasks));
        List<BaseMapping.BaseOverviewGroupView> groups = new ArrayList<>();
        for (BaseTaskRefMapper.TaskListRow task : tasks) {
            groups.add(groupOf(task, kw, dayFrom, dayTo, today(), edits, settled));
        }
        return groups;
    }

    /** 点结对账 (taskId 必填; ym 空 = 当月; 保底按当前 floorQty 现算 = 点结时刻语义) */
    public ReconData recon(long taskId, String ym) {
        BaseTaskEntity task = BaseErrorCode.TASK_NOT_FOUND.require(taskMapper.selectById(taskId));
        access.requireTaskLeader(task);
        YearMonth month = validator.parseYm(ym);
        boolean settled = validator.monthSettled(task, month.toString());
        BigDecimal floor = OaTexts.nvl(task.getFloorQty());
        Map<Long, Map<LocalDate, BigDecimal>> qtyByEmp = dailiesOf(taskId,
                month.atDay(1), month.atEndOfMonth());
        Map<Long, BigDecimal> attendByEmp = attendDaysOf(month);
        List<BaseMapping.BaseReconMemberView> rows = new ArrayList<>();
        for (BaseTaskMemberEntity member : membersInMonth(taskId, month)) {
            rows.add(reconRowOf(member, qtyByEmp.getOrDefault(member.getEmpId(), Map.of()),
                    attendByEmp, settled, floor));
        }
        return new ReconData(BaseMapping.taskRow(taskRefMapper.searchById(taskId), 0, 0),
                month.toString(), settled, task.getFloorQty(), rows);
    }

    /** 单格修改历史 (▲浮层懒加载, 时刻升序; 改回原值两条如实并排; leader 闸同总览) */
    public List<BaseMapping.BaseDailyLogView> dailyHistories(long taskId, long empId, LocalDate date) {
        BaseTaskEntity task = BaseErrorCode.TASK_NOT_FOUND.require(taskMapper.selectById(taskId));
        access.requireTaskLeader(task);
        return dailyLogMapper.histories(taskId, empId, date).stream()
                .map(h -> new BaseMapping.BaseDailyLogView(h.oldQty(), h.newQty(), h.selfFlag(),
                        OaTexts.text(h.operatorName()),
                        h.createdAt() == null ? OaConstants.EMPTY : OaTime.MINUTE.format(h.createdAt())))
                .toList();
    }

    // ==== 总览组行 ====

    private BaseMapping.BaseOverviewGroupView groupOf(BaseTaskRefMapper.TaskListRow task,
            String kw, LocalDate dayFrom, LocalDate dayTo, LocalDate today,
            Map<String, Long> edits, Set<String> settled) {
        Map<Long, Map<LocalDate, BigDecimal>> qtyByEmp = dailiesOf(task.id(), dayFrom, dayTo);
        Set<YearMonth> settledMonths = settledMonthsOf(task.id(), qtyByEmp, settled);
        BigDecimal totalQty = BigDecimal.ZERO;
        List<BaseMapping.BaseOverviewMemberView> members = new ArrayList<>();
        for (BaseTaskMemberEntity member : memberRowsOf(task.id(), kw)) {
            Map<LocalDate, BigDecimal> days = qtyByEmp.getOrDefault(member.getEmpId(), Map.of());
            totalQty = totalQty.add(sumOf(days));
            members.add(overviewRowOf(member, days, edits, settledMonths, dayFrom, dayTo, today));
        }
        return new BaseMapping.BaseOverviewGroupView(
                BaseMapping.taskRow(task, 0, 0), totalQty, members);
    }

    private BaseMapping.BaseOverviewMemberView overviewRowOf(BaseTaskMemberEntity member,
            Map<LocalDate, BigDecimal> days, Map<String, Long> edits,
            Set<YearMonth> settledMonths, LocalDate dayFrom, LocalDate dayTo, LocalDate today) {
        return new BaseMapping.BaseOverviewMemberView(
                member.getEmpId(),
                OaTexts.text(member.getEmpName()),
                days.size(),
                missingDaysOf(member, days, dayFrom, dayTo, today),
                sumOf(days),
                edits.getOrDefault(editKeyOf(member.getTaskId(), member.getEmpId()), 0L),
                cellsOf(days, settledMonths));
    }

    /** 缺填天数 = 区间 ∩ 在册区间 ∩ ≤ 今天 − 已报日 (未来日与不在册日不算缺) */
    private int missingDaysOf(BaseTaskMemberEntity member, Map<LocalDate, BigDecimal> days,
            LocalDate dayFrom, LocalDate dayTo, LocalDate today) {
        LocalDate start = member.getJoinDate() == null || member.getJoinDate().isBefore(dayFrom)
                ? dayFrom : member.getJoinDate();
        LocalDate end = member.getQuitDate() == null || member.getQuitDate().isAfter(dayTo)
                ? dayTo : member.getQuitDate();
        int missing = 0;
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            if (!d.isAfter(today) && !days.containsKey(d)) {
                missing++;
            }
        }
        return missing;
    }

    // ==== 对账行 ====

    private BaseMapping.BaseReconMemberView reconRowOf(BaseTaskMemberEntity member,
            Map<LocalDate, BigDecimal> days, Map<Long, BigDecimal> attendByEmp, boolean settled,
            BigDecimal floor) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal over = BigDecimal.ZERO;
        List<BaseMapping.BaseDayCellView> cells = new ArrayList<>();
        for (LocalDate d : sortedDays(days)) {
            BigDecimal qty = OaTexts.nvl(days.get(d));
            total = total.add(qty);
            over = over.add(qty.subtract(floor).max(BigDecimal.ZERO));
            cells.add(new BaseMapping.BaseDayCellView(OaTime.DATE.format(d), days.get(d), settled));
        }
        return new BaseMapping.BaseReconMemberView(member.getEmpId(),
                OaTexts.text(member.getEmpName()), days.size(), total, over,
                attendByEmp.get(member.getEmpId()), cells);
    }

    // ==== 取数件 ====

    /** 可见任务 (taskId 指定 = 单任务 + leader 闸; 空 = leader 名下 / admin 全部) */
    private List<BaseTaskRefMapper.TaskListRow> visibleTasks(Long taskId) {
        if (taskId != null) {
            BaseTaskEntity task = BaseErrorCode.TASK_NOT_FOUND.require(taskMapper.selectById(taskId));
            access.requireTaskLeader(task);
            return List.of(taskRefMapper.searchById(taskId));
        }
        return taskRefMapper.search(null, null, null, access.overviewLeaderEmpIdOrNull(),
                null, null, BaseConstants.TASK_TYPE_LEGACY);
    }

    private List<BaseTaskMemberEntity> memberRowsOf(long taskId, String kw) {
        List<BaseTaskMemberEntity> rows = memberMapper.selectList(
                Wrappers.<BaseTaskMemberEntity>lambdaQuery()
                        .eq(BaseTaskMemberEntity::getTaskId, taskId)
                        .orderByAsc(BaseTaskMemberEntity::getJoinDate));
        if (!OaTexts.hasText(kw)) {
            return rows;
        }
        String needle = OaTexts.trim(kw);
        return rows.stream().filter(r -> OaTexts.text(r.getEmpName()).contains(needle)).toList();
    }

    /** 区间内日报行 → 人×日量映射 (foldRows 同款一次喂入纯内存折叠) */
    private Map<Long, Map<LocalDate, BigDecimal>> dailiesOf(long taskId, LocalDate from,
            LocalDate to) {
        List<BaseTaskDailyEntity> rows = dailyMapper.selectList(
                Wrappers.<BaseTaskDailyEntity>lambdaQuery()
                        .eq(BaseTaskDailyEntity::getTaskId, taskId)
                        .ge(BaseTaskDailyEntity::getReportDate, from)
                        .le(BaseTaskDailyEntity::getReportDate, to));
        Map<Long, Map<LocalDate, BigDecimal>> byEmp = new LinkedHashMap<>();
        for (BaseTaskDailyEntity row : rows) {
            byEmp.computeIfAbsent(row.getEmpId(), k -> new LinkedHashMap<>())
                    .put(row.getReportDate(), row.getQty());
        }
        return byEmp;
    }

    private Map<String, Long> editCountsOf(String taskIdsCsv, LocalDate from, LocalDate to) {
        return dailyLogMapper.editCounts(taskIdsCsv, from, to).stream().collect(
                Collectors.toMap(r -> editKeyOf(r.taskId(), r.empId()),
                        BaseTaskDailyLogMapper.EditCountRow::editCount));
    }

    /** 任务×点结月键集 (日报格锁态判据单源 = base_task_settle (task_id, ym) 行存在) */
    private Set<String> settledKeysOf(String taskIdsCsv) {
        List<Long> ids = Arrays.stream(taskIdsCsv.split(BaseConstants.SEPARATOR_CSV))
                .map(Long::valueOf).toList();
        return settleMapper.selectList(Wrappers.<BaseTaskSettleEntity>lambdaQuery()
                        .in(BaseTaskSettleEntity::getTaskId, ids)).stream()
                .map(s -> editKeyOf(s.getTaskId(), s.getYm()))
                .collect(Collectors.toSet());
    }

    private Set<YearMonth> settledMonthsOf(long taskId,
            Map<Long, Map<LocalDate, BigDecimal>> qtyByEmp, Set<String> settled) {
        return qtyByEmp.values().stream().flatMap(m -> m.keySet().stream())
                .map(YearMonth::from).distinct()
                .filter(m -> settled.contains(editKeyOf(taskId, m.toString())))
                .collect(Collectors.toSet());
    }

    /** 考勤出勤天数 (查无月报行 = 该人该月未落档/未生成, map 无键 → attendDays 显式 null; V332 起小数) */
    private Map<Long, BigDecimal> attendDaysOf(YearMonth month) {
        Map<Long, BigDecimal> byEmp = new LinkedHashMap<>();
        for (BaseAttendanceRefMapper.MonthlyRow row : attendanceRefMapper
                .monthlyRows(month.getYear(), month.getMonthValue())) {
            byEmp.put(row.employeeId(), row.attendDays());
        }
        return byEmp;
    }

    /** 当月在册成员 (join ≤ 月末 ∧ quit 空或 ≥ 月初; 同 BaseSettleWriteService 口径) */
    private List<BaseTaskMemberEntity> membersInMonth(long taskId, YearMonth month) {
        return memberMapper.selectList(Wrappers.<BaseTaskMemberEntity>lambdaQuery()
                .eq(BaseTaskMemberEntity::getTaskId, taskId)
                .le(BaseTaskMemberEntity::getJoinDate, month.atEndOfMonth())
                .and(w -> w.isNull(BaseTaskMemberEntity::getQuitDate)
                        .or().ge(BaseTaskMemberEntity::getQuitDate, month.atDay(1))));
    }

    private List<BaseMapping.BaseDayCellView> cellsOf(Map<LocalDate, BigDecimal> days,
            Set<YearMonth> settledMonths) {
        List<BaseMapping.BaseDayCellView> cells = new ArrayList<>();
        for (LocalDate d : sortedDays(days)) {
            cells.add(new BaseMapping.BaseDayCellView(OaTime.DATE.format(d), days.get(d),
                    settledMonths.contains(YearMonth.from(d))));
        }
        return cells;
    }

    private List<LocalDate> sortedDays(Map<LocalDate, BigDecimal> days) {
        return days.keySet().stream().sorted().toList();
    }

    private BigDecimal sumOf(Map<LocalDate, BigDecimal> days) {
        return days.values().stream().map(OaTexts::nvl)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String taskIdsCsv(List<BaseTaskRefMapper.TaskListRow> tasks) {
        return tasks.stream().map(t -> String.valueOf(t.id()))
                .collect(Collectors.joining(BaseConstants.SEPARATOR_CSV));
    }

    /** 复合键 (任务×人/任务×月; id 与 ym 不含分隔符) */
    private String editKeyOf(Object left, Object right) {
        return left + BaseConstants.SEPARATOR_KEY + right;
    }

    private LocalDate today() {
        return OaTime.today();
    }
}
