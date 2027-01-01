package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyConfirmsView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper.UserRow;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlySealViewSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlySealViewSupport.SealedEmployee;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月报读服务: 月份分页报表 + 单人月明细 (hros_att_monthly 单表 wrapper, 红线 D19)。
 * 筛选非法折「未筛选」照 dailyPage/punchPage 读侧纪律 (year/month 折数字 + 值域复核);
 * 月表无单一状态列 —— 「状态筛选」以 hasException 组合谓词承接
 * (迟到/早退/缺卡/旷工任一档 >0; 请假不计异常〔自研定案, attendance.md 回填〕)。
 * 部门筛选经员工维表反查圈 id 集合 (D19b 拼列口径, 演示量级 Java 内圈, 空部门短路空页)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceMonthlyQueryService {

    private final AttendanceMonthlyMapper monthlyMapper;
    private final AttendancePeriodService periodService;
    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendanceBaseRefMapper baseRefMapper;
    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceFactory factory;
    private final OrgDataScopeService dataScope;
    private final AttendanceMonthlySealViewSupport sealViewSupport;

    /** 月报表分页: 年月/员工/部门/考勤组/hasException 筛选; 年→月→员工 id 升序 (报表矩阵动线) */
    public PageView<AttendanceMonthlyView> monthlyPage(String year, String month,
            String employeeId, String departmentId, String groupId, Boolean hasException,
            long page, long size) {
        Long yearV = parseYearOrNull(year);
        Long monthV = parseMonthOrNull(month);
        Long empV = OrgIdUtils.parseOrNull(employeeId);
        List<Long> deptScope = departmentScope(departmentId);
        List<Long> groupScope = groupScope(groupId);
        Page<AttendanceMonthlyEntity> paging = PageSupport.of(page, size);
        if (scopeExcludes(deptScope, empV) || scopeExcludes(groupScope, empV)) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        Page<AttendanceMonthlyEntity> result = monthlyMapper.selectPage(
                paging,
                Wrappers.<AttendanceMonthlyEntity>lambdaQuery()
                        .eq(yearV != null, AttendanceMonthlyEntity::getStatYear, yearV)
                        .eq(monthV != null, AttendanceMonthlyEntity::getStatMonth, monthV)
                        .eq(empV != null, AttendanceMonthlyEntity::getEmployeeId, empV)
                        .in(deptScope != null, AttendanceMonthlyEntity::getEmployeeId, deptScope)
                        .in(groupScope != null, AttendanceMonthlyEntity::getEmployeeId, groupScope)
                        .in(visible != null, AttendanceMonthlyEntity::getEmployeeId, visible)
                        // 四项谓词与 AttendanceMonthlyEntity#hasException 同口径 (请假不计异常); 导出复用本方法
                        .and(Boolean.TRUE.equals(hasException), w -> w
                                .gt(AttendanceMonthlyEntity::getLateCount, 0).or()
                                .gt(AttendanceMonthlyEntity::getEarlyCount, 0).or()
                                .gt(AttendanceMonthlyEntity::getMissCardCount, 0).or()
                                .gt(AttendanceMonthlyEntity::getAbsentDays, 0))
                        .orderByDesc(AttendanceMonthlyEntity::getStatYear)
                        .orderByDesc(AttendanceMonthlyEntity::getStatMonth)
                        .orderByAsc(AttendanceMonthlyEntity::getEmployeeId));
        Map<Long, String> names = employeeNames();
        Map<Long, String> userNames = userNames();
        Map<Long, SealedEmployee> seals = sealMap(result.getRecords());
        List<AttendanceMonthlyView> rows = result.getRecords().stream()
                .map(m -> viewOf(m, names.get(m.getEmployeeId()), seals, userNames))
                .toList();
        return PageView.of(result.getTotal(), result.getCurrent(), result.getSize(), rows);
    }

    /** 单人月明细 = 月行 + 当月日结行 (归属日倒序复用 dailyPage, ≤31 行一页兜住); 无月行 ATT-1037 */
    public AttendanceMonthlyDetailView monthlyDetail(String employeeId, String year, String month) {
        Long empV = OrgIdUtils.parseOrNull(employeeId);
        if (empV == null) {
            throw AttendanceErrorCode.EMPLOYEE_NOT_FOUND.of(String.valueOf(employeeId));
        }
        YearMonth ym = YearMonth.of(factory.requireYear(year), factory.requireMonth(month));
        AttendancePeriodService.PeriodWindow window = periodService.ofEmployee(empV, ym);
        LocalDate monthStart = window.start();
        LocalDate monthEnd = window.end();
        AttendanceMonthlyEntity monthly = AttendanceErrorCode.MONTHLY_NOT_FOUND.require(
                monthlyMapper.selectOne(Wrappers.<AttendanceMonthlyEntity>lambdaQuery()
                        .eq(AttendanceMonthlyEntity::getEmployeeId, empV)
                        .eq(AttendanceMonthlyEntity::getStatYear, ym.getYear())
                        .eq(AttendanceMonthlyEntity::getStatMonth, ym.getMonthValue())
                        .last(OaConstants.SQL_LIMIT_ONE)));
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && !visible.contains(monthly.getEmployeeId())) {
            throw AttendanceErrorCode.MONTHLY_NOT_FOUND.of();
        }
        Map<Long, String> names = employeeNames();
        Map<Long, String> userNames = userNames();
        SealedEmployee seal = sealViewSupport.sealOf(empV, ym.getYear(), ym.getMonthValue());
        return new AttendanceMonthlyDetailView(
                AttendanceMapping.monthlyView(monthly, names.get(empV), seal != null && seal.sealed(),
                        seal == null ? null : seal.sealedAt(), userNames.get(monthly.getConfirmedBy())),
                queryService.dailyPage(empV, null, monthStart.toString(), monthEnd.toString(),
                        1, OaConstants.PAGE_MAX_SIZE).rows(),
                missingDays(monthly, empV, ym));
    }

    /** 缺日结天数 (引擎应出勤日 − 当月日结行数) */
    public int missingDays(AttendanceMonthlyEntity monthly, Long employeeId, YearMonth ym) {
        int expected = expectedWorkdays(employeeId, ym);
        int actual = monthly.getShouldDays() == null ? 0 : monthly.getShouldDays();
        return expected <= 0 ? 0 : Math.max(0, expected - actual);
    }

    private int expectedWorkdays(Long employeeId, YearMonth ym) {
        AttendanceGroupEntity group = enabledGroupOf(employeeId);
        if (group == null) {
            return 0;
        }
        AttendancePeriodService.PeriodWindow window = periodService.ofGroup(group, ym);
        LocalDate from = window.start();
        LocalDate last = clampToToday(window.end());
        if (last.isBefore(from)) {
            return 0;
        }
        // 在职区间镜像日结截断口径 (hire_date 起 / 已确认离职最后工作日止; 维表缺行不截断)
        AttendanceEmployeeRefMapper.EmployeeRow row = employeeRows().get(employeeId);
        from = clampFrom(row, from);
        last = clampLast(row, last);
        return countWorkdays(group, employeeId, from, last);
    }

    /** 应出勤统计终点: 未过完的周期只算到今天 */
    private static LocalDate clampToToday(LocalDate end) {
        LocalDate today = OaTime.today();
        return end.isAfter(today) ? today : end;
    }


    /** 入职日晚于月首则以入职日为起点 */
    private static LocalDate clampFrom(AttendanceEmployeeRefMapper.EmployeeRow row, LocalDate from) {
        if (row != null && row.hireDate() != null && row.hireDate().isAfter(from)) {
            return row.hireDate();
        }
        return from;
    }

    /** 已确认离职最后工作日在终点前则以之为终点 */
    private static LocalDate clampLast(AttendanceEmployeeRefMapper.EmployeeRow row, LocalDate last) {
        if (row != null && row.leaveDate() != null && row.leaveDate().isBefore(last)) {
            return row.leaveDate();
        }
        return last;
    }

    /** 区间内排到班的天数 */
    private int countWorkdays(AttendanceGroupEntity group, Long employeeId, LocalDate from, LocalDate last) {
        int count = 0;
        for (LocalDate date = from; !date.isAfter(last); date = date.plusDays(1)) {
            if (calendarService.workShiftFor(group, employeeId, date) != null) {
                count++;
            }
        }
        return count;
    }

    /** 员工所在启用中的考勤组; 无组/组停用 = null */
    private AttendanceGroupEntity enabledGroupOf(Long employeeId) {
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employeeId);
        if (member == null) {
            return null;
        }
        AttendanceGroupEntity group = queryService.findGroupOrNull(member.getGroupId());
        return group != null && Boolean.TRUE.equals(group.getEnabled()) ? group : null;
    }

    /**
     * 全局月度确认状态 (V117 月度确认刀, GET /api/attendance/monthly/confirms):
     * 某年某月全部月行的确认态清单 (员工 id 升序); 非法年/月 = 无「按月」筛选锚点返回空 (确认状态
     * 是按月语义, 不像报表可全量翻)。分页不做〔自研定案: 某月在册月行量级=人数; 确认率聚合后置〕。
     */
    public AttendanceMonthlyConfirmsView monthlyConfirms(String year, String month) {
        Long yearV = OrgIdUtils.parseOrNull(year);
        Long monthV = OrgIdUtils.parseOrNull(month);
        if (yearV == null || monthV == null || yearV < AttendanceConstants.YEAR_MIN
                || yearV > AttendanceConstants.YEAR_MAX || monthV < AttendanceConstants.MONTH_MIN
                || monthV > AttendanceConstants.MONTH_MAX) {
            return new AttendanceMonthlyConfirmsView(List.of());
        }
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new AttendanceMonthlyConfirmsView(List.of());
        }
        List<AttendanceMonthlyEntity> rows = monthlyMapper.selectList(
                Wrappers.<AttendanceMonthlyEntity>lambdaQuery()
                        .eq(AttendanceMonthlyEntity::getStatYear, yearV)
                        .eq(AttendanceMonthlyEntity::getStatMonth, monthV)
                        .in(visible != null, AttendanceMonthlyEntity::getEmployeeId, visible)
                        .orderByAsc(AttendanceMonthlyEntity::getEmployeeId));
        Map<Long, String> names = employeeNames();
        Map<Long, SealedEmployee> seals = sealMap(rows);
        return new AttendanceMonthlyConfirmsView(rows.stream()
                .map(m -> AttendanceMapping.monthlyConfirmRow(m, names.get(m.getEmployeeId()),
                        seals.get(m.getEmployeeId()) != null
                                && seals.get(m.getEmployeeId()).sealed()))
                .toList());
    }

    /** 读筛选年份 (非法/越界折未筛选, 读侧纪律; 与写侧 requireYear 严闸分轨) */
    private Long parseYearOrNull(String raw) {
        return parseInRangeOrNull(raw, AttendanceConstants.YEAR_MIN, AttendanceConstants.YEAR_MAX);
    }

    /** 读筛选月份 1~12 (非法折未筛选) */
    private Long parseMonthOrNull(String raw) {
        return parseInRangeOrNull(raw, AttendanceConstants.MONTH_MIN, AttendanceConstants.MONTH_MAX);
    }

    private Long parseInRangeOrNull(String raw, int min, int max) {
        Long v = OrgIdUtils.parseOrNull(raw);
        return (v == null || v < min || v > max) ? null : v;
    }

    private static boolean scopeExcludes(List<Long> scope, Long employeeId) {
        return scope != null && (scope.isEmpty() || (employeeId != null && !scope.contains(employeeId)));
    }

    private List<Long> departmentScope(String departmentId) {
        Long deptV = OrgIdUtils.parseOrNull(departmentId);
        if (deptV == null) {
            return null;
        }
        return queryService.allEmployeeRows().stream()
                .filter(row -> deptV.equals(row.departmentId()))
                .map(AttendanceEmployeeRefMapper.EmployeeRow::employeeId)
                .toList();
    }

    private List<Long> groupScope(String groupId) {
        Long groupV = OrgIdUtils.parseOrNull(groupId);
        return groupV == null ? null : memberMapper.employeeIdsOfGroup(groupV);
    }

    private Map<Long, String> employeeNames() {
        return queryService.allEmployeeRows().stream().collect(Collectors.toMap(
                AttendanceEmployeeRefMapper.EmployeeRow::employeeId,
                AttendanceEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
    }

    private Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employeeRows() {
        return queryService.allEmployeeRows().stream().collect(Collectors.toMap(
                AttendanceEmployeeRefMapper.EmployeeRow::employeeId, row -> row, (a, b) -> a));
    }

    private Map<Long, String> userNames() {
        return baseRefMapper.allUsers().stream().collect(Collectors.toMap(
                UserRow::id,
                u -> OaTexts.hasText(u.nickname()) ? u.nickname() : OaTexts.text(u.username()), (a, b) -> a));
    }

    private Map<Long, SealedEmployee> sealMap(List<AttendanceMonthlyEntity> rows) {
        return sealViewSupport.sealsOf(rows).stream().collect(Collectors.toMap(
                SealedEmployee::employeeId, seal -> seal, (a, b) -> a));
    }

    private static AttendanceMonthlyView viewOf(AttendanceMonthlyEntity m, String name,
            Map<Long, SealedEmployee> seals, Map<Long, String> userNames) {
        SealedEmployee seal = seals.get(m.getEmployeeId());
        return AttendanceMapping.monthlyView(m, name, seal != null && seal.sealed(),
                seal == null ? null : seal.sealedAt(), userNames.get(m.getConfirmedBy()));
    }
}
