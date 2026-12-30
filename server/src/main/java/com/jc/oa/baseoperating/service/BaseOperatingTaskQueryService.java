package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleDailyEntity;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleEntity;
import com.jc.oa.baseoperating.mapper.BaseOpTaskSettleDailyMapper;
import com.jc.oa.baseoperating.mapper.BaseOpTaskSettleMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper.EmpRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingOrgRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingOrgRefMapper.DeptRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.PricingDetailRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.ProjectRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskDailyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskMemberRow;
import com.jc.oa.baseoperating.mapping.BaseOperatingMapping.BaseOptionView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpDailyLogView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpEmployeeOptionView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpPricingDetailOptionView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpReconMemberView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpSettleEmpSummaryView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpSettleVersionView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpTaskDetailView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpTaskMemberView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpTaskOptionsView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpTaskReconView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpTaskRowView;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.PointGate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营任务、考勤并排核对与版本化量结只读服务。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BaseOperatingTaskQueryService {

    private final BaseOperatingTaskValidator validator;
    private final BaseOperatingTaskAccessValidator accessValidator;
    private final BaseOperatingTaskReconAssembler reconAssembler;
    private final BaseAccessScopeService accessScope;
    private final PointGate pointGate;
    private final BaseOperatingTaskRefMapper taskRefMapper;
    private final BaseOpTaskSettleMapper settleMapper;
    private final BaseOpTaskSettleDailyMapper settleDailyMapper;
    private final BaseOperatingBaseRefMapper baseRefMapper;
    private final BaseOperatingOrgRefMapper orgRefMapper;
    private final BaseOperatingEmpRefMapper empRefMapper;

    /** 基地经营任务列表 */
    public List<OpTaskRowView> tasks(Long baseId, String projectCode, Integer status, String kw) {
        Long projectId = accessValidator.resolveReadableProjectId(baseId, projectCode);
        List<OperatingTaskRow> rows = taskRefMapper.searchOperatingTasks(
                baseId, projectId, status, OaTexts.blankToNull(OaTexts.trim(kw)));
        if (rows.isEmpty()) {
            return List.of();
        }
        String csv = rows.stream().map(r -> String.valueOf(r.id())).collect(Collectors.joining(","));
        Map<Long, Long> memberCounts = new LinkedHashMap<>();
        taskRefMapper.activeMembersByTasks(csv).forEach(m -> memberCounts.merge(m.taskId(), 1L, Long::sum));
        Map<Long, Long> settleCounts = settleMapper.countActiveByTasks(csv).stream()
                .collect(Collectors.toMap(BaseOpTaskSettleMapper.TaskSettleCountRow::taskId,
                        BaseOpTaskSettleMapper.TaskSettleCountRow::cnt));
        return rows.stream()
                .map(r -> BaseOperatingTaskMapping.taskRow(r,
                        memberCounts.getOrDefault(r.id(), 0L),
                        settleCounts.getOrDefault(r.id(), 0L)))
                .toList();
    }

    /** 建任务可选项（基地视角仅出已挂载该基地的明细；项目视角出该项目全部执行计价明细与启用基地） */
    public OpTaskOptionsView options(Long baseId, String projectCode) {
        List<OpPricingDetailOptionView> detailOptions;
        List<BaseOptionView> baseOptions;
        if (OaTexts.hasText(projectCode)) {
            ProjectRow project = validator.requireProjectByCode(projectCode);
            if (!accessValidator.isProjectParticipant(project)) {
                accessScope.requireAnyPoint(BaseOperatingConstants.POINT_VIEW, BaseOperatingConstants.POINT_TASK);
                accessScope.requireBaseAccess(baseId);
            }
            List<PricingDetailRow> details = taskRefMapper.projectExecutionDetails(project.id(), baseId);
            if (!accessValidator.isProjectOwner(project) && pointGate.holds(BaseOperatingConstants.POINT_TASK)) {
                details = details.stream().filter(PricingDetailRow::mountedToBase).toList();
            }
            detailOptions = details.stream().map(BaseOperatingTaskMapping::pricingOption).toList();
            baseOptions = baseRefMapper.allBases().stream()
                    .filter(b -> b.operatingEnabled() && b.status() == 1)
                    .map(BaseOperatingTaskMapping::baseOption)
                    .toList();
        } else {
            accessScope.requireAnyPoint(BaseOperatingConstants.POINT_VIEW, BaseOperatingConstants.POINT_TASK);
            long verifiedBaseId = accessScope.requireBaseAccess(baseId);
            detailOptions = taskRefMapper.mountedDetailsForBase(verifiedBaseId).stream()
                    .map(BaseOperatingTaskMapping::pricingOption).toList();
            baseOptions = baseRefMapper.allBases().stream()
                    .filter(b -> b.id() == verifiedBaseId)
                    .map(BaseOperatingTaskMapping::baseOption).toList();
        }
        return new OpTaskOptionsView(detailOptions, buildEmployeeOptions(baseId), baseOptions);
    }

    /** 任务详情（含成员、临时支援提示、历次量结版本与逐人逐日快照） */
    public OpTaskDetailView detail(long taskId) {
        OperatingTaskRow task = validator.requireOperatingTask(taskId);
        accessValidator.requireCanReadTask(task);
        List<OpTaskMemberView> memberViews = buildDetailMembers(task);
        List<OpSettleVersionView> settleViews = loadSettleVersions(taskId, null);
        long activeMembers = memberViews.stream().filter(OpTaskMemberView::active).count();
        long activeSettleCount = settleViews.stream()
                .filter(s -> BaseOperatingConstants.SETTLE_STATUS_ACTIVE.equals(s.status()))
                .count();
        return new OpTaskDetailView(
                BaseOperatingTaskMapping.taskRow(task, activeMembers, activeSettleCount),
                memberViews, settleViews,
                accessValidator.canManageQuietly(task),
                accessValidator.canOperateQuietly(task));
    }

    /** 考勤与日报并排核对（无异常说明门禁；突出显示非出勤日/未日结报量或已出勤未报量） */
    public OpTaskReconView reconciliation(long taskId, String rawYm) {
        OperatingTaskRow task = validator.requireOperatingTask(taskId);
        accessValidator.requireCanReadTask(task);
        YearMonth ym = validator.parseYmOrCurrent(rawYm);
        List<OpSettleVersionView> monthVersions = loadSettleVersions(taskId, ym.toString());
        OpSettleVersionView activeSettle = monthVersions.stream()
                .filter(s -> BaseOperatingConstants.SETTLE_STATUS_ACTIVE.equals(s.status()))
                .findFirst().orElse(null);
        boolean settled = activeSettle != null;

        List<TaskMemberRow> allMembers = taskRefMapper.taskMembers(taskId);
        List<TaskDailyRow> dailies = taskRefMapper.taskDailies(taskId, ym.atDay(1), ym.atEndOfMonth());
        Map<Long, Map<LocalDate, BigDecimal>> qtyByEmpDate = new LinkedHashMap<>();
        BigDecimal monthTotalQty = BigDecimal.ZERO;
        for (TaskDailyRow d : dailies) {
            qtyByEmpDate.computeIfAbsent(d.empId(), k -> new LinkedHashMap<>()).put(d.reportDate(), d.qty());
            monthTotalQty = monthTotalQty.add(OaTexts.nvl(d.qty()));
        }

        List<OpReconMemberView> memberViews = reconAssembler.buildReconMembers(
                task, allMembers, dailies, qtyByEmpDate, ym, OaTime.today(),
                settled, empByIdMap(), deptByIdMap());
        return buildReconResponse(task, ym, activeSettle, monthTotalQty, allMembers, memberViews, monthVersions);
    }

    /** 单格日报修改留痕 */
    public List<OpDailyLogView> dailyLogs(long taskId, long empId, String rawDate) {
        OperatingTaskRow task = validator.requireOperatingTask(taskId);
        accessValidator.requireCanReadTask(task);
        LocalDate date = validator.parseDailyDate(rawDate);
        return taskRefMapper.taskDailyLogs(taskId, empId, date).stream()
                .map(BaseOperatingTaskMapping::dailyLog)
                .toList();
    }

    private OpTaskReconView buildReconResponse(OperatingTaskRow task, YearMonth ym,
            OpSettleVersionView activeSettle, BigDecimal monthTotalQty, List<TaskMemberRow> allMembers,
            List<OpReconMemberView> memberViews, List<OpSettleVersionView> monthVersions) {
        boolean settled = activeSettle != null;
        List<String> days = new ArrayList<>();
        for (int day = 1; day <= ym.lengthOfMonth(); day++) {
            days.add(ym.atDay(day).toString());
        }
        long activeCount = allMembers.stream().filter(m -> m.quitDate() == null).count();
        long activeSettles = settleMapper.countActiveByTasks(String.valueOf(task.id())).stream()
                .mapToLong(BaseOpTaskSettleMapper.TaskSettleCountRow::cnt).sum();
        return new OpTaskReconView(
                BaseOperatingTaskMapping.taskRow(task, activeCount, activeSettles),
                ym.toString(), settled, activeSettle == null ? null : activeSettle.versionNo(),
                monthTotalQty, !settled && monthTotalQty.signum() == 0,
                accessValidator.canOperateQuietly(task) && !settled,
                pointGate.holds(BaseOperatingConstants.POINT_ATTENDANCE_SCHEDULE_EDIT),
                pointGate.holds(BaseOperatingConstants.POINT_ATTENDANCE_ADJUST_EDIT),
                days, memberViews, monthVersions);
    }

    private List<OpTaskMemberView> buildDetailMembers(OperatingTaskRow task) {
        Map<Long, EmpRow> empById = empByIdMap();
        Map<Long, DeptRow> deptById = deptByIdMap();
        Map<Long, String> baseNameById = baseNameByIdMap();
        return taskRefMapper.taskMembers(task.id()).stream().map(m -> {
            EmpRow emp = empById.get(m.empId());
            Long ownBaseId = emp == null ? null : accessScope.resolveOwnBaseIdByDept(emp.departmentId());
            String deptName = deptNameOf(emp, deptById);
            String ownBaseName = ownBaseId == null ? "" : OaTexts.text(baseNameById.get(ownBaseId));
            return BaseOperatingTaskMapping.memberView(m, emp, deptName, ownBaseId, ownBaseName, task.baseId());
        }).toList();
    }

    private List<OpSettleVersionView> loadSettleVersions(long taskId, String ymOrNull) {
        var wrapper = Wrappers.<BaseOpTaskSettleEntity>lambdaQuery().eq(BaseOpTaskSettleEntity::getTaskId, taskId);
        if (ymOrNull != null) {
            wrapper.eq(BaseOpTaskSettleEntity::getYm, ymOrNull);
        }
        List<BaseOpTaskSettleEntity> settles = settleMapper.selectList(
                wrapper.orderByDesc(BaseOpTaskSettleEntity::getYm).orderByDesc(BaseOpTaskSettleEntity::getVersionNo));
        if (settles.isEmpty()) {
            return List.of();
        }
        List<Long> settleIds = settles.stream().map(BaseOpTaskSettleEntity::getId).toList();
        Map<Long, List<BaseOpTaskSettleDailyEntity>> dailiesBySettle = settleDailyMapper.selectList(
                Wrappers.<BaseOpTaskSettleDailyEntity>lambdaQuery()
                        .in(BaseOpTaskSettleDailyEntity::getSettleId, settleIds)
                        .orderByAsc(BaseOpTaskSettleDailyEntity::getEmpId)
                        .orderByAsc(BaseOpTaskSettleDailyEntity::getReportDate))
                .stream().collect(Collectors.groupingBy(BaseOpTaskSettleDailyEntity::getSettleId));
        return settles.stream().map(s -> toSettleVersionView(s, dailiesBySettle)).toList();
    }

    private static OpSettleVersionView toSettleVersionView(BaseOpTaskSettleEntity settle,
            Map<Long, List<BaseOpTaskSettleDailyEntity>> dailiesBySettle) {
        List<BaseOpTaskSettleDailyEntity> sDailies = dailiesBySettle.getOrDefault(settle.getId(), List.of());
        Map<Long, BigDecimal> empTotalMap = new LinkedHashMap<>();
        Map<Long, String> empNameMap = new LinkedHashMap<>();
        for (BaseOpTaskSettleDailyEntity d : sDailies) {
            empTotalMap.merge(d.getEmpId(), OaTexts.nvl(d.getQty()), BigDecimal::add);
            empNameMap.putIfAbsent(d.getEmpId(), OaTexts.text(d.getEmpName()));
        }
        List<OpSettleEmpSummaryView> empTotals = empTotalMap.entrySet().stream()
                .map(e -> new OpSettleEmpSummaryView(e.getKey(), empNameMap.get(e.getKey()), e.getValue()))
                .toList();
        return BaseOperatingTaskMapping.settleVersion(settle, empTotals, sDailies);
    }

    private List<OpEmployeeOptionView> buildEmployeeOptions(Long targetBaseId) {
        Map<Long, DeptRow> deptById = deptByIdMap();
        Map<Long, String> baseNameById = baseNameByIdMap();
        return empRefMapper.allEmployees().stream()
                .filter(e -> e.workStatus() >= BaseOperatingConstants.EMPLOYEE_ON_DUTY_MIN
                        && e.workStatus() <= BaseOperatingConstants.EMPLOYEE_ON_DUTY_MAX)
                .map(e -> {
                    Long ownBaseId = accessScope.resolveOwnBaseIdByDept(e.departmentId());
                    String ownBaseName = ownBaseId == null ? "" : OaTexts.text(baseNameById.get(ownBaseId));
                    return BaseOperatingTaskMapping.employeeOption(
                            e, deptNameOf(e, deptById), ownBaseId, ownBaseName, targetBaseId);
                }).toList();
    }

    private static String deptNameOf(EmpRow emp, Map<Long, DeptRow> deptById) {
        if (emp == null || emp.departmentId() == null) {
            return "";
        }
        DeptRow dept = deptById.get(emp.departmentId());
        return dept == null ? "" : OaTexts.text(dept.name());
    }

    private Map<Long, EmpRow> empByIdMap() {
        return empRefMapper.allEmployees().stream()
                .collect(Collectors.toMap(EmpRow::employeeId, e -> e, (a, b) -> a, LinkedHashMap::new));
    }

    private Map<Long, DeptRow> deptByIdMap() {
        return orgRefMapper.allDepartments().stream()
                .collect(Collectors.toMap(DeptRow::id, d -> d, (a, b) -> a, LinkedHashMap::new));
    }

    private Map<Long, String> baseNameByIdMap() {
        return baseRefMapper.allBases().stream()
                .collect(Collectors.toMap(BaseRow::id, BaseRow::name, (a, b) -> a, LinkedHashMap::new));
    }
}
