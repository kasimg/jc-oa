package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceAdjustConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceDailyAdjustLogView;
import com.jc.oa.hros.attendance.dto.AttendanceMatrixRowView;
import com.jc.oa.hros.attendance.dto.AttendanceMatrixRowView.AttendanceMatrixDayCell;
import com.jc.oa.hros.attendance.entity.AttendanceDailyAdjustEntity;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceScheduleEntity;
import com.jc.oa.hros.attendance.enums.AttendanceAdjustValueEnum;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyAdjustMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceScheduleMapper;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人×日考勤矩阵读面 (刀 E, GET /api/attendance/matrix 与 /daily-adjust/logs)。
 * 矩阵行 = 在职员工 (数据范围裁剪同 /schedules 口径), 列 = 当月 1~31 逐日; 格 = 日结派生
 * 状态 + 班次锚 + adjust 贴片标记, 锁态 = 该员工当前组该月已封账 (全格锁灰; V292 组封账态)。
 * 三表区间一次取全 + 组封账集一次取全 + Java 按 (员工, 日期) 合并 (演示量级拼合口径, 红线 19b)。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AttendanceMatrixQueryService {

    private final AttendanceDailyMapper dailyMapper;
    private final AttendanceDailyAdjustMapper adjustMapper;
    private final AttendanceScheduleMapper scheduleMapper;
    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendanceGroupMonthQueryService groupMonthQueryService;
    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceFactory factory;
    private final OrgDataScopeService dataScope;
    private final AttendancePeriodService periodService;

    /** 矩阵: year/month 缺省折当月 (严闸 ATT-1035/1036); groupId 可选筛; 选中保密区排班制组时
     *  日期轴改 21~20 周期窗口; 行序 = 员工 id 升序 */
    public List<AttendanceMatrixRowView> matrix(String year, String month, String groupId) {
        YearMonth ym = YearMonth.of(
                OaTexts.hasText(year) ? factory.requireYear(year) : OaTime.today().getYear(),
                OaTexts.hasText(month) ? factory.requireMonth(month) : OaTime.today().getMonthValue());
        Map<Long, Long> groupByEmp = memberMapper.selectList(
                        Wrappers.<AttendanceGroupMemberEntity>lambdaQuery())
                .stream().collect(Collectors.toMap(AttendanceGroupMemberEntity::getEmployeeId,
                        AttendanceGroupMemberEntity::getGroupId, (a, b) -> a, LinkedHashMap::new));
        Long groupFilter = OrgIdUtils.parseOrNull(groupId);
        List<EmployeeRow> employees = resolveRows(groupFilter, groupByEmp);
        if (employees.isEmpty()) {
            return List.of();
        }
        Set<Long> empIds = employees.stream().map(EmployeeRow::employeeId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();
        AttendanceGroupEntity selectedGroup = groupFilter == null ? null
                : queryService.findGroupOrNull(groupFilter);
        if (selectedGroup != null && periodService.isSpecialGroup(selectedGroup)) {
            AttendancePeriodService.PeriodWindow window = periodService.ofGroup(selectedGroup, ym);
            from = window.start();
            to = window.end();
        }
        MonthCells cells = loadMonthCells(empIds, from, to, ym, groupByEmp);
        Map<Long, AttendanceGroupEntity> groups = groupById(empIds, groupByEmp);
        Map<Long, String> shiftNames = new LinkedHashMap<>();
        List<AttendanceMatrixRowView> rows = new ArrayList<>();
        for (EmployeeRow employee : employees) {
            rows.add(rowView(employee, from, to,
                    cells.dailies.getOrDefault(employee.employeeId(), List.of()),
                    cells.schedules.getOrDefault(employee.employeeId(), Map.of()),
                    cells.adjusts.getOrDefault(employee.employeeId(), Map.of()),
                    cells.locked.contains(employee.employeeId()),
                    groups.get(employee.employeeId()), shiftNames));
        }
        return rows;
    }

    /** ▲留痕: 某人某日调整历史 (倒序 = 最新在前; 员工查无 ATT-1010, 日期非法 ATT-1030) */
    public List<AttendanceDailyAdjustLogView> adjustLogs(String employeeId, String date) {
        Long parsed = OrgIdUtils.parseOrNull(employeeId);
        LocalDate workDate = OaTime.parseDate(date);
        AttendanceErrorCode.DATE_INVALID.require(workDate);
        AttendanceErrorCode.EMPLOYEE_NOT_FOUND.require(parsed);
        return adjustMapper.selectList(Wrappers.<AttendanceDailyAdjustEntity>lambdaQuery()
                        .eq(AttendanceDailyAdjustEntity::getEmployeeId, parsed)
                        .eq(AttendanceDailyAdjustEntity::getWorkDate, workDate)
                        .orderByDesc(AttendanceDailyAdjustEntity::getId))
                .stream().map(AttendanceMatrixQueryService::logView).toList();
    }

    // ------------------------------------------------------------ 内部

    /** 矩阵行集: 在职 (1~3) ∩ 数据范围 ∩ 组筛, id 升序; 空数据范围 (visible 空集) = 空行 */
    private List<EmployeeRow> resolveRows(Long groupFilter, Map<Long, Long> groupByEmp) {
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return List.of();
        }
        return queryService.allEmployeeRows().stream()
                .filter(r -> r.workStatus() >= AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                        && r.workStatus() <= AttendanceConstants.EMPLOYEE_ON_DUTY_MAX)
                .filter(r -> visible == null || visible.contains(r.employeeId()))
                .filter(r -> groupFilter == null
                        || groupFilter.equals(groupByEmp.get(r.employeeId())))
                .sorted(Comparator.comparingLong(EmployeeRow::employeeId))
                .toList();
    }

    /**
     * 矩阵四源装载行 (日结/排班/adjust/锁态; 三表按员工分组 + 排班/adjust 按日期折 Map)。
     * 有意不用 record —— accessor 返回 Map 触发红线① (Map 出参禁令), 字段直取无方法面。
     */
    private static final class MonthCells {
        final Map<Long, List<AttendanceDailyEntity>> dailies;
        final Map<Long, Map<LocalDate, AttendanceScheduleEntity>> schedules;
        final Map<Long, Map<LocalDate, AttendanceDailyAdjustEntity>> adjusts;
        final Set<Long> locked;

        private MonthCells(Map<Long, List<AttendanceDailyEntity>> dailies,
                Map<Long, Map<LocalDate, AttendanceScheduleEntity>> schedules,
                Map<Long, Map<LocalDate, AttendanceDailyAdjustEntity>> adjusts, Set<Long> locked) {
            this.dailies = dailies;
            this.schedules = schedules;
            this.adjusts = adjusts;
            this.locked = locked;
        }
    }

    /** 三表区间一次取全 + 锁集 (锁判据 = 员工当前组该月已封账, 单源 hros_att_group_month); 拼合口径红线 19b */
    private MonthCells loadMonthCells(Set<Long> empIds, LocalDate from, LocalDate to, YearMonth ym,
            Map<Long, Long> groupByEmp) {
        Map<Long, List<AttendanceDailyEntity>> dailies = dailyMapper.selectList(
                        Wrappers.<AttendanceDailyEntity>lambdaQuery()
                                .in(AttendanceDailyEntity::getEmployeeId, empIds)
                                .ge(AttendanceDailyEntity::getWorkDate, from)
                                .le(AttendanceDailyEntity::getWorkDate, to))
                .stream().collect(Collectors.groupingBy(AttendanceDailyEntity::getEmployeeId));
        Map<Long, Map<LocalDate, AttendanceScheduleEntity>> schedules = scheduleMapper.selectList(
                        Wrappers.<AttendanceScheduleEntity>lambdaQuery()
                                .in(AttendanceScheduleEntity::getEmployeeId, empIds)
                                .ge(AttendanceScheduleEntity::getWorkDate, from)
                                .le(AttendanceScheduleEntity::getWorkDate, to))
                .stream().collect(Collectors.groupingBy(AttendanceScheduleEntity::getEmployeeId,
                        Collectors.toMap(AttendanceScheduleEntity::getWorkDate,
                                Function.identity(), (a, b) -> a, LinkedHashMap::new)));
        Map<Long, Map<LocalDate, AttendanceDailyAdjustEntity>> adjusts = adjustMapper.selectList(
                        Wrappers.<AttendanceDailyAdjustEntity>lambdaQuery()
                                .in(AttendanceDailyAdjustEntity::getEmployeeId, empIds)
                                .ge(AttendanceDailyAdjustEntity::getWorkDate, from)
                                .le(AttendanceDailyAdjustEntity::getWorkDate, to)
                                // append-only 最新一条生效 (照重算链 latestAdjustOf 方向): id 倒序后
                                // 保先到 = 最新行 —— (a,b)->a+无排序会把同日首次调整展示成已覆盖旧值
                                // (2026-11-12 e2e 实测逮住; 首修 (a,b)->b 方向又反, 本条为准)
                                .orderByDesc(AttendanceDailyAdjustEntity::getId))
                .stream().collect(Collectors.groupingBy(AttendanceDailyAdjustEntity::getEmployeeId,
                        Collectors.toMap(AttendanceDailyAdjustEntity::getWorkDate,
                                Function.identity(), (a, b) -> a, LinkedHashMap::new)));
        return new MonthCells(dailies, schedules, adjusts,
                lockedEmployees(empIds, groupByEmp, from, to, ym));
    }

    /** 封账锁集: 普通组看该周期标签; 保密区排班制组看与该自然月重叠的周期标签任一封账 */
    private Set<Long> lockedEmployees(Set<Long> empIds, Map<Long, Long> groupByEmp,
            LocalDate from, LocalDate to, YearMonth ym) {
        Set<Long> sealedGroups = groupMonthQueryService.sealedGroupIds(ym.getYear(), ym.getMonthValue());
        Set<Long> locked = new LinkedHashSet<>();
        for (Long id : empIds) {
            Long gid = groupByEmp.get(id);
            if (gid == null) {
                continue;
            }
            AttendanceGroupEntity group = queryService.findGroupOrNull(gid);
            boolean lockedNow = periodService.isSpecialGroup(group)
                    ? periodService.overlapping(group, from, to).stream()
                            .anyMatch(w -> groupMonthQueryService.isSealed(gid,
                                    w.label().getYear(), w.label().getMonthValue()))
                    : sealedGroups.contains(gid);
            if (lockedNow) {
                locked.add(id);
            }
        }
        return locked;
    }

    private AttendanceMatrixRowView rowView(EmployeeRow employee, LocalDate from, LocalDate to,
            List<AttendanceDailyEntity> dailies, Map<LocalDate, AttendanceScheduleEntity> schedules,
            Map<LocalDate, AttendanceDailyAdjustEntity> adjusts, boolean locked,
            AttendanceGroupEntity group, Map<Long, String> shiftNames) {
        Map<LocalDate, AttendanceDailyEntity> dailyByDate = dailies.stream().collect(
                Collectors.toMap(AttendanceDailyEntity::getWorkDate, Function.identity(),
                        (a, b) -> a, LinkedHashMap::new));
        List<AttendanceMatrixDayCell> days = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            AttendanceDailyEntity daily = dailyByDate.get(date);
            AttendanceDailyAdjustEntity adjust = adjusts.get(date);
            AttendanceScheduleEntity schedule = schedules.get(date);
            days.add(new AttendanceMatrixDayCell(date.toString(),
                    daily == null ? null : daily.getStatus(),
                    daily == null ? null : AttendanceDailyStatusEnum.textOf(daily.getStatus()),
                    adjust == null ? null : adjust.getAdjustValue(),
                    adjust == null ? null : AttendanceAdjustValueEnum.textOf(adjust.getAdjustValue()),
                    schedule == null ? null : schedule.getShiftId(),
                    schedule == null ? null : shiftNameOf(schedule.getShiftId(), shiftNames)));
        }
        return new AttendanceMatrixRowView(employee.employeeId(), employee.empName(),
                group == null ? null : group.getId(),
                group == null ? null : OaTexts.text(group.getName()),
                group == null ? null : group.getAttendanceType(), locked, days);
    }

    /** 行组信息 (组行缓存 per 矩阵一次; 已删组 = null 行不带组) */
    private Map<Long, AttendanceGroupEntity> groupById(Set<Long> empIds, Map<Long, Long> groupByEmp) {
        Map<Long, AttendanceGroupEntity> cached = new LinkedHashMap<>();
        Map<Long, AttendanceGroupEntity> out = new LinkedHashMap<>();
        for (Long empId : empIds) {
            Long groupId = groupByEmp.get(empId);
            if (groupId == null) {
                continue;
            }
            out.put(empId, cached.computeIfAbsent(groupId, id -> queryService.findGroupOrNull(id)));
        }
        return out;
    }

    /** 班次名快照（按矩阵请求本地缓存，消除人×日 N+1 查表） */
    private String shiftNameOf(Long shiftId, Map<Long, String> shiftNames) {
        if (shiftId == null) {
            return OaConstants.EMPTY;
        }
        return shiftNames.computeIfAbsent(shiftId, id -> {
            var shift = calendarService.shiftById(id);
            return shift == null ? OaConstants.EMPTY : OaTexts.text(shift.getName());
        });
    }

    /** 留痕行视图 (文案列服务端单点出, 前端只拼 time+text) */
    private static AttendanceDailyAdjustLogView logView(AttendanceDailyAdjustEntity a) {
        return new AttendanceDailyAdjustLogView(a.getId(), a.getAdjustValue(),
                AttendanceAdjustValueEnum.textOf(a.getAdjustValue()),
                a.getDerivedStatus(), AttendanceDailyStatusEnum.textOf(a.getDerivedStatus()),
                OaTexts.text(a.getReason()), a.getSource(), sourceTextOf(a.getSource()),
                a.getCreatedAt() == null ? null : a.getCreatedAt().toString());
    }

    /** 调整来源文案 (1 矩阵手改 / 2 审批回写) */
    private static String sourceTextOf(Integer source) {
        if (source == null) {
            return OaConstants.EMPTY;
        }
        return source == AttendanceAdjustConstants.ADJUST_SOURCE_APPROVAL
                ? AttendanceAdjustConstants.TEXT_ADJUST_SOURCE_APPROVAL
                : AttendanceAdjustConstants.TEXT_ADJUST_SOURCE_MANUAL;
    }
}
