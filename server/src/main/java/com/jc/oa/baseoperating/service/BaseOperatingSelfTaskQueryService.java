package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleDailyEntity;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleEntity;
import com.jc.oa.baseoperating.mapper.BaseOpTaskSettleDailyMapper;
import com.jc.oa.baseoperating.mapper.BaseOpTaskSettleMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingSelfTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingSelfTaskRefMapper.SelfDailyEditLogKeyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskDailyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskMemberRow;
import com.jc.oa.baseoperating.mapping.BaseOperatingSelfTaskMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingSelfTaskMapping.SelfDailyRowView;
import com.jc.oa.baseoperating.mapping.BaseOperatingSelfTaskMapping.SelfSettleVersionView;
import com.jc.oa.baseoperating.mapping.BaseOperatingSelfTaskMapping.SelfTaskRowView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpDailyLogView;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工自助：本人基地经营任务只读查询服务 (ADR-0017)。
 *
 * <p>严格边界：
 * 1) 身份一律由服务端会话反查员工档案，未绑定返回空集；
 * 2) 仅返回 OPERATING 基地经营任务 (含已退出、已完成、已终止供历史只读核对)；
 * 3) 不叠加组织子树过滤，跨基地与总部临时支援人员只要在任务成员名单内即正常可见；
 * 4) 强制只返回本人日报、本人修改/代改留痕与本人量结快照，绝不透出同组他人数据。</p>
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BaseOperatingSelfTaskQueryService {

    private record TaskDateKey(long taskId, LocalDate date) {
    }

    private final BaseOperatingTaskValidator validator;
    private final BaseOperatingTaskAccessValidator accessValidator;
    private final BaseOperatingTaskRefMapper taskRefMapper;
    private final BaseOperatingSelfTaskRefMapper selfTaskRefMapper;
    private final BaseOpTaskSettleMapper settleMapper;
    private final BaseOpTaskSettleDailyMapper settleDailyMapper;

    /** 查询本人基地经营任务、指定月份本人日报明细与历次量结版本 (本人隔离) */
    public List<SelfTaskRowView> selfTasks(String rawYm) {
        Long myEmpId = accessValidator.currentEmpIdOrNull();
        if (myEmpId == null) {
            return List.of();
        }
        YearMonth ym = validator.parseYmOrCurrent(rawYm);
        List<OperatingTaskRow> tasks = selfTaskRefMapper.myOperatingTasks(myEmpId);
        if (tasks.isEmpty()) {
            return List.of();
        }
        String ymStr = ym.toString();
        String today = OaTime.DATE.format(OaTime.today());
        Map<Long, TaskMemberRow> membershipByTask = membershipMap(myEmpId);
        Map<Long, List<TaskDailyRow>> myDailiesByTask = selfTaskRefMapper
                .myTaskDailies(myEmpId, ym.atDay(1), ym.atEndOfMonth()).stream()
                .collect(Collectors.groupingBy(TaskDailyRow::taskId));
        Map<TaskDateKey, Long> editCountByTaskDate = editCountMap(
                selfTaskRefMapper.myTaskDailyEditLogKeys(myEmpId, ym.atDay(1), ym.atEndOfMonth()));
        List<Long> taskIds = tasks.stream().map(OperatingTaskRow::id).toList();
        Map<Long, List<SelfSettleVersionView>> settlesByTask = loadMySettleVersions(taskIds, myEmpId);

        return tasks.stream()
                .map(task -> toSelfTaskRow(task, membershipByTask.get(task.id()), ymStr, today,
                        myDailiesByTask.getOrDefault(task.id(), List.of()),
                        editCountByTaskDate, settlesByTask.getOrDefault(task.id(), List.of())))
                .toList();
    }

    private SelfTaskRowView toSelfTaskRow(OperatingTaskRow task, TaskMemberRow membership,
            String ymStr, String today, List<TaskDailyRow> rawDailies,
            Map<TaskDateKey, Long> editCountByTaskDate, List<SelfSettleVersionView> taskSettles) {
        List<SelfDailyRowView> dailyViews = rawDailies.stream()
                .map(d -> new SelfDailyRowView(
                        OaTime.DATE.format(d.reportDate()),
                        OaTexts.nvl(d.qty()),
                        editCountByTaskDate.getOrDefault(new TaskDateKey(task.id(), d.reportDate()), 0L)))
                .toList();
        BigDecimal monthMyTotal = rawDailies.stream()
                .map(d -> OaTexts.nvl(d.qty()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        SelfSettleVersionView activeMonthSettle = taskSettles.stream()
                .filter(s -> ymStr.equals(s.ym())
                        && BaseOperatingConstants.SETTLE_STATUS_ACTIVE.equals(s.status()))
                .findFirst()
                .orElse(null);
        return BaseOperatingSelfTaskMapping.selfTaskRow(
                task, membership, ymStr, today,
                dailyViews, monthMyTotal, activeMonthSettle, taskSettles);
    }

    /** 查询本人指定任务指定日期的修改/代改留痕 (强制绑定当前登录人员工 id，仅限本人参与的 OPERATING 任务) */
    public List<OpDailyLogView> selfDailyLogs(long taskId, String rawDate) {
        Long myEmpId = accessValidator.currentEmpIdOrNull();
        if (myEmpId == null) {
            return List.of();
        }
        OperatingTaskRow task = taskRefMapper.findOperatingTask(taskId);
        if (task == null) {
            return List.of();
        }
        boolean participated = selfTaskRefMapper.myTaskMemberships(myEmpId).stream()
                .anyMatch(m -> m.taskId() == taskId);
        if (!participated) {
            return List.of();
        }
        LocalDate date = validator.parseDailyDate(rawDate);
        return taskRefMapper.taskDailyLogs(taskId, myEmpId, date).stream()
                .map(BaseOperatingTaskMapping::dailyLog)
                .toList();
    }

    private Map<Long, TaskMemberRow> membershipMap(long myEmpId) {
        Map<Long, TaskMemberRow> map = new LinkedHashMap<>();
        for (TaskMemberRow row : selfTaskRefMapper.myTaskMemberships(myEmpId)) {
            TaskMemberRow existing = map.get(row.taskId());
            if (existing == null || (existing.quitDate() != null && row.quitDate() == null)) {
                map.put(row.taskId(), row);
            }
        }
        return map;
    }

    private Map<TaskDateKey, Long> editCountMap(List<SelfDailyEditLogKeyRow> keys) {
        Map<TaskDateKey, Long> counts = new LinkedHashMap<>();
        for (SelfDailyEditLogKeyRow k : keys) {
            if (k.reportDate() != null) {
                counts.merge(new TaskDateKey(k.taskId(), k.reportDate()), 1L, Long::sum);
            }
        }
        return counts;
    }

    private Map<Long, List<SelfSettleVersionView>> loadMySettleVersions(List<Long> taskIds, long myEmpId) {
        if (taskIds.isEmpty()) {
            return Map.of();
        }
        List<BaseOpTaskSettleEntity> settles = settleMapper.selectList(
                Wrappers.<BaseOpTaskSettleEntity>lambdaQuery()
                        .in(BaseOpTaskSettleEntity::getTaskId, taskIds)
                        .orderByDesc(BaseOpTaskSettleEntity::getYm)
                        .orderByDesc(BaseOpTaskSettleEntity::getVersionNo));
        if (settles.isEmpty()) {
            return Map.of();
        }
        List<Long> settleIds = settles.stream().map(BaseOpTaskSettleEntity::getId).toList();
        Map<Long, List<BaseOpTaskSettleDailyEntity>> mySnapshotsBySettle = settleDailyMapper.selectList(
                        Wrappers.<BaseOpTaskSettleDailyEntity>lambdaQuery()
                                .in(BaseOpTaskSettleDailyEntity::getSettleId, settleIds)
                                .eq(BaseOpTaskSettleDailyEntity::getEmpId, myEmpId)
                                .orderByAsc(BaseOpTaskSettleDailyEntity::getReportDate))
                .stream()
                .collect(Collectors.groupingBy(BaseOpTaskSettleDailyEntity::getSettleId));
        return settles.stream()
                .collect(Collectors.groupingBy(
                        BaseOpTaskSettleEntity::getTaskId,
                        LinkedHashMap::new,
                        Collectors.mapping(
                                s -> BaseOperatingSelfTaskMapping.settleVersion(
                                        s, mySnapshotsBySettle.getOrDefault(s.getId(), List.of())),
                                Collectors.toList())));
    }
}
