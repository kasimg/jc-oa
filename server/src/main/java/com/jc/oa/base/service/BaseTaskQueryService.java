package com.jc.oa.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.entity.BaseTaskDailyEntity;
import com.jc.oa.base.entity.BaseTaskMemberEntity;
import com.jc.oa.base.entity.BaseTaskSettleEntity;
import com.jc.oa.base.entity.BaseTaskSettleRowEntity;
import com.jc.oa.base.mapping.BaseMapping;
import com.jc.oa.base.mapper.BaseTaskSettleLogMapper;
import com.jc.oa.base.mapper.BaseTaskDailyMapper;
import com.jc.oa.base.mapper.BaseTaskRefMapper;
import com.jc.oa.base.mapper.BaseTaskMemberMapper;
import com.jc.oa.base.mapper.BaseTaskOperatingSettleRefMapper;
import com.jc.oa.base.mapper.BaseTaskSettleMapper;
import com.jc.oa.base.mapper.BaseTaskSettleRowMapper;
import com.jc.oa.base.service.support.BaseAccessValidator;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务读服务 (行集/详情/日报/量结四读面)。行级数据域 = 「所在分公司子树」等档位
 * 的可见组织节点集 (visibleDeptIdsOrNull → deptIdsCsv, null = 不受限, 空集 = 全拒),
 * 与四 hros 域「复刻域自带身份闸」同口径。
 * V457: Web 老页 (byProject / byBase) 仅出 LEGACY 老任务; App 我的任务 (mine) 同时出 LEGACY 与 OPERATING。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class BaseTaskQueryService {

    private final BaseTaskRefMapper taskRefMapper;
    private final BaseTaskMemberMapper memberMapper;
    private final BaseTaskDailyMapper dailyMapper;
    private final BaseTaskSettleMapper settleMapper;
    private final BaseTaskOperatingSettleRefMapper opSettleRefMapper;
    private final BaseTaskSettleRowMapper rowMapper;
    private final BaseTaskSettleLogMapper settleLogMapper;
    private final BaseTaskValidator validator;
    private final BaseAccessValidator access;
    private final OrgDataScopeService dataScope;

    /** 任务行集 (tab: byProject 默认 / byBase / mine 我的任务; 数据域随行) */
    public List<BaseMapping.BaseTaskRowView> tasks(String tab, String projectCode, Long baseId,
            Integer status) {
        String tabValue = validator.checkTabFilter(tab);
        validator.checkStatusFilter(status);
        boolean isMine = BaseConstants.TAB_MINE.equals(tabValue);
        Long mineEmpId = isMine ? access.currentEmpIdOrNull() : null;
        if (isMine && mineEmpId == null) {
            return List.of();
        }
        String deptCsv = resolveDeptCsv(isMine);
        Long projectId = resolveProjectId(tabValue, projectCode);
        String taskType = isMine ? null : BaseConstants.TASK_TYPE_LEGACY;
        List<BaseTaskRefMapper.TaskListRow> rows = taskRefMapper.search(
                projectId, baseId, status, null, mineEmpId, deptCsv, taskType);
        return rows.isEmpty() ? List.of() : enrichTaskRows(rows);
    }

    private String resolveDeptCsv(boolean isMine) {
        // tab=mine 按本人在册成员直接放行，不叠加组织子树过滤（ADR-0017）
        Set<Long> visibleDepts = isMine ? null : dataScope.visibleDeptIdsOrNull();
        return visibleDepts == null ? null
                : visibleDepts.stream().map(String::valueOf).collect(Collectors.joining(BaseConstants.SEPARATOR_CSV));
    }

    private Long resolveProjectId(String tabValue, String projectCode) {
        return BaseConstants.TAB_BY_BASE.equals(tabValue) || !OaTexts.hasText(projectCode)
                ? null : access.projectIdOf(projectCode);
    }

    private List<BaseMapping.BaseTaskRowView> enrichTaskRows(List<BaseTaskRefMapper.TaskListRow> rows) {
        String csv = rows.stream().map(row -> String.valueOf(row.id()))
                .collect(Collectors.joining(BaseConstants.SEPARATOR_CSV));
        Map<Long, Long> memberCounts = memberMapper.countActiveByTasks(csv).stream()
                .collect(Collectors.toMap(BaseTaskMemberMapper.TaskCountRow::taskId,
                        BaseTaskMemberMapper.TaskCountRow::cnt));
        Map<Long, Long> settledCounts = settleMapper.countByTasks(csv).stream()
                .collect(Collectors.toMap(BaseTaskSettleMapper.TaskCountRow::taskId,
                        BaseTaskSettleMapper.TaskCountRow::cnt));
        return rows.stream()
                .map(row -> BaseMapping.taskRow(row,
                        memberCounts.getOrDefault(row.id(), 0L),
                        settledCounts.getOrDefault(row.id(), 0L)))
                .toList();
    }

    /** 任务详情壳 (任务行 + 成员 + 量结留痕 + 各月量结) */
    public BaseMapping.BaseTaskDetailView view(long id) {
        BaseTaskRefMapper.TaskListRow row = BaseErrorCode.TASK_NOT_FOUND.require(taskRefMapper.searchById(id));
        List<BaseMapping.BaseMemberView> members = memberMapper.selectList(
                        Wrappers.<BaseTaskMemberEntity>lambdaQuery()
                                .eq(BaseTaskMemberEntity::getTaskId, id)
                                .orderByAsc(BaseTaskMemberEntity::getJoinDate))
                .stream().map(BaseMapping::member).toList();
        List<BaseMapping.BaseSettleLogView> logs = settleLogMapper.listByTask(id)
                .stream().map(BaseMapping::settleLog).toList();
        List<BaseMapping.BaseSettleView> settles = BaseConstants.TASK_TYPE_OPERATING.equals(row.taskType())
                ? operatingSettlesOf(id)
                : settlesOf(id);
        long memberCount = members.stream().filter(BaseMapping.BaseMemberView::active).count();
        return new BaseMapping.BaseTaskDetailView(
                BaseMapping.taskRow(row, memberCount, settles.size()),
                members, logs, settles);
    }

    /** 日报月历行 (任务 × 月; 单量原样, 超量值看量结页) */
    public List<BaseMapping.BaseDailyRowView> dailies(long taskId, String ym) {
        YearMonth month = validator.parseYm(ym);
        return dailyMapper.selectList(Wrappers.<BaseTaskDailyEntity>lambdaQuery()
                        .eq(BaseTaskDailyEntity::getTaskId, taskId)
                        .ge(BaseTaskDailyEntity::getReportDate, month.atDay(1))
                        .le(BaseTaskDailyEntity::getReportDate, month.atEndOfMonth())
                        .orderByAsc(BaseTaskDailyEntity::getReportDate)
                        .orderByAsc(BaseTaskDailyEntity::getEmpId))
                .stream()
                .map(BaseMapping::dailyRow)
                .toList();
    }

    /** 各月量结 (含人明细; OPERATING 任务投影生效中 ACTIVE 版本供 App 只读查看) */
    public List<BaseMapping.BaseSettleView> settles(long taskId) {
        BaseTaskRefMapper.TaskListRow task = taskRefMapper.searchById(taskId);
        if (task != null && BaseConstants.TASK_TYPE_OPERATING.equals(task.taskType())) {
            return operatingSettlesOf(taskId);
        }
        return settlesOf(taskId);
    }

    private List<BaseMapping.BaseSettleView> operatingSettlesOf(long taskId) {
        return opSettleRefMapper.activeSettles(taskId).stream()
                .map(s -> {
                    Map<Long, BigDecimal> totalByEmp = new LinkedHashMap<>();
                    Map<Long, String> nameByEmp = new LinkedHashMap<>();
                    for (var r : opSettleRefMapper.settleDailyRows(s.id())) {
                        totalByEmp.merge(r.empId(), OaTexts.nvl(r.qty()), BigDecimal::add);
                        nameByEmp.putIfAbsent(r.empId(), OaTexts.text(r.empName()));
                    }
                    List<BaseMapping.BaseSettleRowView> rows = totalByEmp.entrySet().stream()
                            .map(e -> new BaseMapping.BaseSettleRowView(e.getKey(), e.getKey(),
                                    nameByEmp.get(e.getKey()), e.getValue()))
                            .toList();
                    BigDecimal total = OaTexts.nvl(s.totalQty());
                    return new BaseMapping.BaseSettleView(s.id(), s.ym(),
                            s.settledAt() == null ? "" : OaTime.DATE_TIME.format(s.settledAt()),
                            OaTexts.text(s.settledName()), total, rows);
                })
                .toList();
    }

    private List<BaseMapping.BaseSettleView> settlesOf(long taskId) {
        List<BaseTaskSettleEntity> settles = settleMapper.selectList(
                Wrappers.<BaseTaskSettleEntity>lambdaQuery()
                        .eq(BaseTaskSettleEntity::getTaskId, taskId)
                        .orderByDesc(BaseTaskSettleEntity::getYm));
        if (settles.isEmpty()) {
            return List.of();
        }
        Map<Long, List<BaseTaskSettleRowEntity>> rowsBySettle = rowMapper.selectList(
                        Wrappers.<BaseTaskSettleRowEntity>lambdaQuery()
                                .in(BaseTaskSettleRowEntity::getSettleId,
                                        settles.stream().map(BaseTaskSettleEntity::getId).toList()))
                .stream()
                .collect(Collectors.groupingBy(BaseTaskSettleRowEntity::getSettleId));
        return settles.stream()
                .map(settle -> BaseMapping.settle(settle,
                        rowsBySettle.getOrDefault(settle.getId(), List.of())))
                .toList();
    }
}
