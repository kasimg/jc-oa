package com.jc.oa.hros.attendance.service.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.dto.AttendanceMatrixRowView;
import com.jc.oa.hros.attendance.dto.AttendanceMatrixRowView.AttendanceMatrixDayCell;
import com.jc.oa.hros.attendance.entity.AttendanceDailyAdjustEntity;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceScheduleEntity;
import com.jc.oa.hros.attendance.enums.AttendanceAdjustValueEnum;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyAdjustMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.attendance.mapper.AttendanceScheduleMapper;
import com.jc.oa.hros.attendance.service.AttendanceCalendarService;
import com.jc.oa.hros.attendance.service.AttendanceQueryService;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地考勤人×日矩阵装配支撑 (ticket 02): 绕开 HQ 组织数据域构建基地矩阵.
 */
@Component
@RequiredArgsConstructor
public class AttendanceBaseOperatingMatrixSupport {

    private final AttendanceDailyMapper dailyMapper;
    private final AttendanceDailyAdjustMapper adjustMapper;
    private final AttendanceScheduleMapper scheduleMapper;
    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;

    /** 基地矩阵装配 (按指定人员集 + 组别 + 锁态; 绕开 OrgDataScopeService) */
    public List<AttendanceMatrixRowView> buildMatrix(YearMonth ym, List<EmployeeRow> employees,
            Map<Long, Long> groupByEmp, Set<Long> lockedEmpIds) {
        if (employees.isEmpty()) {
            return List.of();
        }
        Set<Long> empIds = employees.stream().map(EmployeeRow::employeeId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();
        Map<Long, List<AttendanceDailyEntity>> dailies = dailiesByEmployee(empIds, from, to);
        Map<Long, Map<LocalDate, AttendanceScheduleEntity>> schedules = schedulesByEmployee(empIds, from, to);
        Map<Long, Map<LocalDate, AttendanceDailyAdjustEntity>> adjusts = adjustsByEmployee(empIds, from, to);
        Map<Long, AttendanceGroupEntity> groups = groupCache(groupByEmp.values());
        Map<Long, String> shiftNames = new LinkedHashMap<>();
        List<AttendanceMatrixRowView> out = new ArrayList<>();
        for (EmployeeRow emp : employees) {
            AttendanceGroupEntity g = groups.get(groupByEmp.get(emp.employeeId()));
            out.add(matrixRow(emp, ym, dailies.getOrDefault(emp.employeeId(), List.of()),
                    schedules.getOrDefault(emp.employeeId(), Map.of()),
                    adjusts.getOrDefault(emp.employeeId(), Map.of()),
                    lockedEmpIds.contains(emp.employeeId()), g, shiftNames));
        }
        return out;
    }

    private Map<Long, List<AttendanceDailyEntity>> dailiesByEmployee(Set<Long> empIds, LocalDate from, LocalDate to) {
        return dailyMapper.selectList(Wrappers.<AttendanceDailyEntity>lambdaQuery()
                        .in(AttendanceDailyEntity::getEmployeeId, empIds)
                        .ge(AttendanceDailyEntity::getWorkDate, from)
                        .le(AttendanceDailyEntity::getWorkDate, to))
                .stream().collect(Collectors.groupingBy(AttendanceDailyEntity::getEmployeeId));
    }

    private Map<Long, Map<LocalDate, AttendanceScheduleEntity>> schedulesByEmployee(
            Set<Long> empIds, LocalDate from, LocalDate to) {
        return scheduleMapper.selectList(Wrappers.<AttendanceScheduleEntity>lambdaQuery()
                        .in(AttendanceScheduleEntity::getEmployeeId, empIds)
                        .ge(AttendanceScheduleEntity::getWorkDate, from)
                        .le(AttendanceScheduleEntity::getWorkDate, to))
                .stream().collect(Collectors.groupingBy(AttendanceScheduleEntity::getEmployeeId,
                        Collectors.toMap(AttendanceScheduleEntity::getWorkDate,
                                Function.identity(), (a, b) -> a, LinkedHashMap::new)));
    }

    private Map<Long, Map<LocalDate, AttendanceDailyAdjustEntity>> adjustsByEmployee(
            Set<Long> empIds, LocalDate from, LocalDate to) {
        return adjustMapper.selectList(Wrappers.<AttendanceDailyAdjustEntity>lambdaQuery()
                        .in(AttendanceDailyAdjustEntity::getEmployeeId, empIds)
                        .ge(AttendanceDailyAdjustEntity::getWorkDate, from)
                        .le(AttendanceDailyAdjustEntity::getWorkDate, to)
                        .orderByDesc(AttendanceDailyAdjustEntity::getId))
                .stream().collect(Collectors.groupingBy(AttendanceDailyAdjustEntity::getEmployeeId,
                        Collectors.toMap(AttendanceDailyAdjustEntity::getWorkDate,
                                Function.identity(), (a, b) -> a, LinkedHashMap::new)));
    }

    private AttendanceMatrixRowView matrixRow(EmployeeRow emp, YearMonth ym,
            List<AttendanceDailyEntity> dailies, Map<LocalDate, AttendanceScheduleEntity> schedules,
            Map<LocalDate, AttendanceDailyAdjustEntity> adjusts, boolean locked,
            AttendanceGroupEntity group, Map<Long, String> shiftNames) {
        Map<LocalDate, AttendanceDailyEntity> dailyByDate = dailies.stream().collect(
                Collectors.toMap(AttendanceDailyEntity::getWorkDate, Function.identity(),
                        (a, b) -> a, LinkedHashMap::new));
        List<AttendanceMatrixDayCell> days = new ArrayList<>();
        for (int day = 1; day <= ym.lengthOfMonth(); day++) {
            LocalDate date = ym.atDay(day);
            days.add(matrixDayCell(date, dailyByDate.get(date), adjusts.get(date),
                    schedules.get(date), shiftNames));
        }
        return new AttendanceMatrixRowView(emp.employeeId(), emp.empName(),
                group == null ? null : group.getId(),
                group == null ? null : OaTexts.text(group.getName()),
                group == null ? null : group.getAttendanceType(), locked, days);
    }

    private AttendanceMatrixDayCell matrixDayCell(LocalDate date, AttendanceDailyEntity d,
            AttendanceDailyAdjustEntity adj, AttendanceScheduleEntity sched,
            Map<Long, String> shiftNames) {
        String shiftName = OaConstants.EMPTY;
        if (sched != null && sched.getShiftId() != null) {
            shiftName = shiftNames.computeIfAbsent(sched.getShiftId(), id -> {
                var shift = calendarService.shiftById(id);
                return shift == null ? OaConstants.EMPTY : OaTexts.text(shift.getName());
            });
        }
        return new AttendanceMatrixDayCell(date.toString(),
                d == null ? null : d.getStatus(),
                d == null ? null : AttendanceDailyStatusEnum.textOf(d.getStatus()),
                adj == null ? null : adj.getAdjustValue(),
                adj == null ? null : AttendanceAdjustValueEnum.textOf(adj.getAdjustValue()),
                sched == null ? null : sched.getShiftId(),
                shiftName);
    }

    private Map<Long, AttendanceGroupEntity> groupCache(Iterable<Long> groupIds) {
        Map<Long, AttendanceGroupEntity> map = new LinkedHashMap<>();
        for (Long gid : groupIds) {
            if (gid != null && !map.containsKey(gid)) {
                map.put(gid, queryService.findGroupOrNull(gid));
            }
        }
        return map;
    }
}
