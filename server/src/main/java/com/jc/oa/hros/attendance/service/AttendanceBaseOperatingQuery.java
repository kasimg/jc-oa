package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceDailyAdjustLogView;
import com.jc.oa.hros.attendance.dto.AttendanceDailyView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupOptionView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupView;
import com.jc.oa.hros.attendance.dto.AttendanceMatrixRowView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleLeavesView;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulePlansView;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulesView;
import com.jc.oa.hros.attendance.dto.AttendanceShiftView;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceSchedulePlanEntity;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceSchedulePlanMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.service.support.AttendanceBaseOperatingMatrixSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceBaseOperatingScopeSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceBaseOperatingSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceBaseOperatingSupport.BaseNameIndex;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地考勤只读门面 (ticket 02): 仅供 baseoperating 域消费, 按基地归属与历史封账固化 base_id 查数,
 * 不受 HQ OrgDataScopeService 组织范围剪裁。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class AttendanceBaseOperatingQuery {

    private final AttendanceSchedulePlanMapper planMapper;
    private final AttendanceDailyMapper dailyMapper;
    private final AttendanceMonthlyMapper monthlyMapper;
    private final AttendanceQueryService queryService;
    private final AttendanceOptionsQueryService optionsQueryService;
    private final AttendanceScheduleQueryService scheduleQueryService;
    private final AttendanceMatrixQueryService matrixQueryService;
    private final AttendanceMonthlyQueryService monthlyQueryService;
    private final AttendanceBaseValidator baseValidator;
    private final AttendanceBaseOperatingSupport support;
    private final AttendanceBaseOperatingScopeSupport scopeSupport;
    private final AttendanceBaseOperatingMatrixSupport matrixSupport;
    private final AttendanceFactory factory;
    private final AttendanceBaseFilterQueryService baseFilterQueryService;

    /** 解析考勤组所属基地 id (查无组 ATT-1001; 总部组返回 null) */
    public Long resolveGroupBaseId(Long groupId) {
        AttendanceGroupEntity g = AttendanceErrorCode.GROUP_NOT_FOUND.require(queryService.findGroupOrNull(groupId));
        return g.getBaseId();
    }

    /** 解析组×月历史归属基地: 已封账/存在月行优先取固化 base_id, 否则取组现 base_id */
    public Long resolveGroupMonthOrGroupBaseId(Long groupId, int year, int month) {
        AttendanceGroupEntity g = AttendanceErrorCode.GROUP_NOT_FOUND.require(queryService.findGroupOrNull(groupId));
        AttendanceGroupMonthEntity gm = support.findGroupMonth(g.getId(), year, month);
        return gm != null ? gm.getBaseId() : g.getBaseId();
    }

    /** 解析周期计划所属基地 id */
    public Long resolvePlanBaseId(Long planId) {
        AttendanceSchedulePlanEntity plan = AttendanceErrorCode.PLAN_NOT_FOUND.require(
                planId == null ? null : planMapper.selectById(planId));
        return resolveGroupBaseId(plan.getGroupId());
    }

    /** 解析员工当前考勤组所属基地 id (未挂组 ATT-1033) */
    public Long resolveEmployeeCurrentGroupBaseId(Long employeeId) {
        if (employeeId == null) {
            throw AttendanceErrorCode.EMPLOYEE_NOT_FOUND.of("");
        }
        AttendanceGroupEntity group = AttendanceErrorCode.EMPLOYEE_NO_GROUP.require(
                queryService.groupOfEmployee(employeeId));
        return group.getBaseId();
    }

    /** 解析员工在指定年月的历史基地归属 (已封账快照 > 当前考勤组 > 当前部门基地) */
    public Long resolveEmployeeHistoryBaseId(Long employeeId, int year, int month) {
        if (employeeId == null) {
            return null;
        }
        AttendanceGroupMonthEntity sealed = support.sealedMonthForEmployee(employeeId, year, month);
        if (sealed != null) {
            return sealed.getBaseId();
        }
        AttendanceGroupEntity group = queryService.groupOfEmployee(employeeId);
        if (group != null) {
            return group.getBaseId();
        }
        return queryService.allEmployeeRows().stream()
                .filter(r -> r.employeeId() == employeeId)
                .map(r -> baseValidator.resolveEnabledBaseIdByDept(r.departmentId()))
                .findFirst().orElse(null);
    }

    /** 解析员工在指定日期的调整留痕归属基地 */
    public Long resolveEmployeeDateBaseId(Long employeeId, LocalDate date) {
        return resolveEmployeeHistoryBaseId(employeeId, date.getYear(), date.getMonthValue());
    }

    /** 基地考勤组分页 (兼容无表头筛选参数旧调用)。 */
    public PageView<AttendanceGroupView> groups(long baseId, String keyword, Boolean enabled, long page, long size) {
        return groups(baseId, "baseOperatingAttGroups", keyword, enabled, null, null, null, page, size);
    }

    /** 基地考勤组分页 (只出 base_id = baseId, 支持表头筛选与排序)。 */
    public PageView<AttendanceGroupView> groups(long baseId, String readKey, String keyword, Boolean enabled,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        return baseFilterQueryService.groups(
                baseId, readKey, keyword, enabled, colFilters, sortKey, sortDir, page, size);
    }

    /** 基地考勤组交叉分面聚合 (严格锁定 base_id = baseId)。 */
    public TableFacetResult groupFacets(long baseId, String readKey, String keyword, Boolean enabled,
            String colFilters, String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        return baseFilterQueryService.groupFacets(
                baseId, readKey, keyword, enabled, colFilters, sortKey, sortDir, facetCol, facetKw, limit);
    }

    public List<AttendanceGroupOptionView> groupOptions(long baseId) { return scopeSupport.groupOptions(baseId); }
    public AttendanceGroupDetailView groupDetail(long groupId) { return scopeSupport.groupDetail(groupId); }
    public List<AttendanceShiftView> shiftOptions() { return optionsQueryService.shiftOptions(); }

    /** 基地排班表 (只留本基地考勤组成员) */
    public AttendanceSchedulesView schedules(long baseId, String from, String to, Long groupId, Long employeeId) {
        Set<Long> allowedEmps = scopeSupport.baseCurrentMemberIds(baseId, groupId);
        AttendanceSchedulesView raw = scheduleQueryService.schedules(from, to,
                groupId == null ? null : String.valueOf(groupId),
                employeeId == null ? null : String.valueOf(employeeId));
        return new AttendanceSchedulesView(raw.rows().stream()
                .filter(r -> allowedEmps.contains(r.employeeId())).toList());
    }

    /** 基地排班请假覆盖 */
    public AttendanceScheduleLeavesView scheduleLeaves(long baseId, String from, String to, Long employeeId) {
        Set<Long> allowedEmps = scopeSupport.baseCurrentMemberIds(baseId, null);
        AttendanceScheduleLeavesView raw = scheduleQueryService.leaves(from, to,
                employeeId == null ? null : String.valueOf(employeeId));
        return new AttendanceScheduleLeavesView(raw.rows().stream()
                .filter(r -> allowedEmps.contains(r.employeeId())).toList());
    }

    /** 基地周期计划列表 */
    public AttendanceSchedulePlansView schedulePlans(long baseId, Long groupId) {
        Set<Long> allowedGroupIds = support.groupsOfBase(baseId).stream()
                .map(AttendanceGroupEntity::getId).collect(Collectors.toSet());
        AttendanceSchedulePlansView raw = scheduleQueryService.plans(
                groupId == null ? null : String.valueOf(groupId));
        return new AttendanceSchedulePlansView(raw.rows().stream()
                .filter(p -> allowedGroupIds.contains(p.groupId())).toList());
    }

    /** 基地人×日矩阵 (支持已封账快照) */
    public List<AttendanceMatrixRowView> matrix(long baseId, String year, String month, Long groupId) {
        YearMonth ym = YearMonth.of(
                OaTexts.hasText(year) ? factory.requireYear(year) : OaTime.today().getYear(),
                OaTexts.hasText(month) ? factory.requireMonth(month) : OaTime.today().getMonthValue());
        Map<Long, Long> groupByEmp = new LinkedHashMap<>();
        support.groupBindingIndex(baseId).copyInto(groupByEmp);
        Set<Long> locked = new LinkedHashSet<>();
        Set<Long> targetEmpIds = scopeSupport.resolveMatrixTargets(baseId, ym, groupId, groupByEmp, locked);
        if (targetEmpIds.isEmpty()) {
            return List.of();
        }
        List<EmployeeRow> employees = queryService.allEmployeeRows().stream()
                .filter(r -> targetEmpIds.contains(r.employeeId()))
                .sorted(Comparator.comparingLong(EmployeeRow::employeeId)).toList();
        return matrixSupport.buildMatrix(ym, employees, groupByEmp, locked);
    }

    public List<AttendanceDailyAdjustLogView> adjustLogs(String employeeId, String date) {
        return matrixQueryService.adjustLogs(employeeId, date);
    }

    /** 基地月报表分页 (兼容无表头筛选参数旧调用)。 */
    public PageView<AttendanceMonthlyView> monthlies(long baseId, String year, String month,
            Long groupId, Boolean hasException, long page, long size) {
        return monthlies(baseId, "baseOperatingAttMonthlies", year, month, groupId, hasException,
                null, null, null, page, size);
    }

    /** 基地月报表分页 (支持历史封账快照、固化 base_id 归属与表头筛选排序)。 */
    public PageView<AttendanceMonthlyView> monthlies(long baseId, String readKey, String year, String month,
            Long groupId, Boolean hasException, String colFilters, String sortKey, String sortDir,
            long page, long size) {
        return baseFilterQueryService.monthlies(baseId, readKey, year, month, groupId,
                hasException, colFilters, sortKey, sortDir, page, size);
    }

    /** 基地月报表交叉分面聚合 (严格受基地范围与历史封账固化 base_id 约束)。 */
    public TableFacetResult monthlyFacets(long baseId, String readKey, String year, String month,
            Long groupId, Boolean hasException, String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        return baseFilterQueryService.monthlyFacets(baseId, readKey, year, month, groupId,
                hasException, colFilters, sortKey, sortDir, facetCol, facetKw, limit);
    }

    /** 基地单人月明细 (绕开 HQ OrgDataScopeService) */
    public AttendanceMonthlyDetailView monthlyDetail(String employeeId, int year, int month) {
        Long empV = OrgIdUtils.parseOrNull(employeeId);
        if (empV == null) {
            throw AttendanceErrorCode.EMPLOYEE_NOT_FOUND.of(String.valueOf(employeeId));
        }
        AttendanceMonthlyEntity monthly = AttendanceErrorCode.MONTHLY_NOT_FOUND.require(
                monthlyMapper.selectOne(Wrappers.<AttendanceMonthlyEntity>lambdaQuery()
                        .eq(AttendanceMonthlyEntity::getEmployeeId, empV)
                        .eq(AttendanceMonthlyEntity::getStatYear, year)
                        .eq(AttendanceMonthlyEntity::getStatMonth, month)
                        .last(OaConstants.SQL_LIMIT_ONE)));
        YearMonth ym = YearMonth.of(year, month);
        AttendanceGroupMonthEntity sealed = support.sealedMonthForEmployee(empV, year, month);
        BaseNameIndex names = support.nameIndex();
        List<AttendanceDailyEntity> dailies = dailyMapper.selectList(Wrappers.<AttendanceDailyEntity>lambdaQuery()
                .eq(AttendanceDailyEntity::getEmployeeId, empV)
                .ge(AttendanceDailyEntity::getWorkDate, ym.atDay(1))
                .le(AttendanceDailyEntity::getWorkDate, ym.atEndOfMonth())
                .orderByDesc(AttendanceDailyEntity::getWorkDate));
        Map<Long, String> groupNames = support.groupsOfBase(resolveEmployeeHistoryBaseId(empV, year, month)).stream()
                .collect(Collectors.toMap(AttendanceGroupEntity::getId, AttendanceGroupEntity::getName, (a, b) -> a));
        List<AttendanceDailyView> dailyViews = dailies.stream()
                .map(d -> AttendanceMapping.dailyView(d, names.employee(empV), groupNames.get(d.getGroupId())))
                .toList();
        return new AttendanceMonthlyDetailView(support.toMonthlyView(monthly, names, sealed),
                dailyViews, monthlyQueryService.missingDays(monthly, empV, ym));
    }
}
