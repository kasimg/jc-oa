package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.AttendanceLeaveSchemaConstants;
import com.jc.oa.hros.attendance.AttendanceLeaveSchemaErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaView;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveSchemaEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveSchemaMapper;
import com.jc.oa.hros.attendance.service.support.AttendanceEmployeeSource;
import com.jc.oa.hros.attendance.util.AttendanceSchemaAssignParser;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 非年假方案员工分配的校验 (V348/V349): 起止日期 (ATT-1121/1030/1031)、年度天数 (ATT-1123)、
 * 员工选择 (ATT-1124; 编辑保留已选离职员工)、结束日期不早于今天/已到期锁定 (ATT-1128/1127)、
 * 同员工同假种同年度到期日必须一致 (ATT-1126)。
 * (AttendanceLeaveSchemaValidator 拆出, 守 Checkstyle 300 行线)
 */
@Component
@RequiredArgsConstructor
public class AttendanceLeaveSchemaAssignValidator {

    private final AttendanceLeaveSchemaMapper schemaMapper;
    private final AttendanceEmployeeSource employeeSource;

    /** 非年假分配校验 + 归一化 (start/end/员工/年度天数) */
    public AssignSpec validate(AttendanceLeaveSchemaSaveRequest req, AttendanceLeaveSchemaEntity existing,
            Integer leaveType) {
        LocalDate start = requiredDate(req.startDate());
        LocalDate end = requiredDate(req.endDate());
        if (start.isAfter(end)) {
            throw AttendanceErrorCode.DATE_RANGE_INVALID.of(end, start);
        }
        List<Long> employeeIds = parseEmployees(req.employeeIds(), existing);
        List<AttendanceLeaveSchemaView.YearDays> yearDays = parseYearDays(req.yearDays(), start, end);
        requireEndDateAllowed(existing, leaveType, end);
        AssignSpec assign = new AssignSpec(start, end, employeeIds, yearDays);
        requireNoExpiryConflict(leaveType, assign, existing);
        return assign;
    }

    /** V349 结束日期闸: 已到期方案锁定结束日期; 非已到期原样保留者不得早于今天 */
    private void requireEndDateAllowed(AttendanceLeaveSchemaEntity existing, Integer leaveType,
            LocalDate end) {
        LocalDate today = OaTime.today();
        LocalDate oldEnd = existing == null || isAnnual(existing.getLeaveType()) ? null
                : existing.getEndDate();
        boolean expiredOld = oldEnd != null && oldEnd.isBefore(today);
        if (expiredOld && !end.equals(oldEnd)) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_EXPIRED_END_DATE_LOCKED.of();
        }
        boolean retainExpired = expiredOld && Objects.equals(existing.getLeaveType(), leaveType)
                && end.equals(oldEnd);
        if (end.isBefore(today) && !retainExpired) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_END_DATE_PAST.of();
        }
    }

    /** V349 同员工×同假种×同年度: 到期日必须一致 (禁止不同到期日叠加) */
    private void requireNoExpiryConflict(Integer leaveType, AssignSpec assign,
            AttendanceLeaveSchemaEntity existing) {
        List<AttendanceLeaveSchemaEntity> others = schemaMapper.selectList(
                Wrappers.<AttendanceLeaveSchemaEntity>lambdaQuery()
                        .eq(AttendanceLeaveSchemaEntity::getLeaveType, leaveType)
                        .ne(existing != null, AttendanceLeaveSchemaEntity::getId,
                                existing == null ? null : existing.getId())
                        .isNotNull(AttendanceLeaveSchemaEntity::getEndDate));
        Conflict conflict = findConflict(assign, others);
        if (conflict != null) {
            AttendanceLeaveSchemaEntity other = conflict.other();
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_EXPIRY_CONFLICT.of(
                    employeeName(conflict.employeeId()), conflict.year(),
                    AttendanceLeaveTypeEnum.textOf(leaveType), other.getEndDate(),
                    OaTexts.text(other.getName()));
        }
    }

    private Conflict findConflict(AssignSpec assign, List<AttendanceLeaveSchemaEntity> others) {
        Set<Integer> newYears = positiveYears(assign.yearDays());
        List<AttendanceLeaveSchemaEntity> different = others.stream()
                .filter(o -> o.getEndDate() != null && !o.getEndDate().equals(assign.endDate()))
                .toList();
        for (AttendanceLeaveSchemaEntity other : different) {
            Map<Long, Set<Integer>> otherAlloc = allocationOf(other);
            for (Long employeeId : assign.employeeIds()) {
                Integer year = conflictYear(otherAlloc.get(employeeId), newYears);
                if (year != null) {
                    return new Conflict(employeeId, year, other);
                }
            }
        }
        return null;
    }

    private Map<Long, Set<Integer>> allocationOf(AttendanceLeaveSchemaEntity other) {
        Set<Integer> years = positiveYears(
                AttendanceSchemaAssignParser.parseYearDays(other.getYearDays()));
        Map<Long, Set<Integer>> out = new LinkedHashMap<>();
        for (Long employeeId : AttendanceSchemaAssignParser.parseEmployeeIds(other.getEmployeeIds())) {
            out.put(employeeId, years);
        }
        return out;
    }

    private static Set<Integer> positiveYears(List<AttendanceLeaveSchemaView.YearDays> yearDays) {
        Set<Integer> years = new HashSet<>();
        for (AttendanceLeaveSchemaView.YearDays day : yearDays) {
            if (day.days() != null && day.days().signum() > 0) {
                years.add(day.year());
            }
        }
        return years;
    }

    private static Integer conflictYear(Set<Integer> otherYears, Set<Integer> newYears) {
        if (otherYears == null) {
            return null;
        }
        for (Integer year : otherYears) {
            if (newYears.contains(year)) {
                return year;
            }
        }
        return null;
    }

    private String employeeName(Long employeeId) {
        return employeeSource.activeEmployees().stream()
                .filter(row -> employeeId.equals(row.employeeId()))
                .map(AttendanceEmployeeRefMapper.EmployeeRow::empName)
                .findFirst().orElse(OaTexts.text(employeeId));
    }

    private LocalDate requiredDate(String raw) {
        if (!OaTexts.hasText(OaTexts.trim(OaTexts.text(raw)))) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_EXPIRY_RANGE_REQUIRED.of();
        }
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw AttendanceErrorCode.DATE_INVALID.of(raw);
        }
        return date;
    }

    private List<AttendanceLeaveSchemaView.YearDays> parseYearDays(String raw, LocalDate start,
            LocalDate end) {
        List<Map<String, Object>> items = OaTexts.hasText(raw) ? OaJsonb.readList(raw) : List.of();
        if (items.isEmpty()) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_YEAR_DAYS_INVALID.of();
        }
        Set<Integer> seen = new HashSet<>();
        List<AttendanceLeaveSchemaView.YearDays> out = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Map<String, Object> item : items) {
            AttendanceLeaveSchemaView.YearDays day = yearDayOf(item);
            requireValidYearDay(day, start, end, seen);
            out.add(day);
            total = total.add(day.days());
        }
        if (total.signum() <= 0) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_YEAR_DAYS_INVALID.of();
        }
        out.sort(Comparator.comparing(AttendanceLeaveSchemaView.YearDays::year));
        return out;
    }

    private AttendanceLeaveSchemaView.YearDays yearDayOf(Map<String, Object> item) {
        Object rawYear = item.get(AttendanceLeaveSchemaConstants.YEAR_DAY_KEY_YEAR);
        Integer year = rawYear == null ? null : OaTexts.intOr(String.valueOf(rawYear), null);
        BigDecimal days = OaTexts.num(item.get(AttendanceLeaveSchemaConstants.YEAR_DAY_KEY_DAYS));
        if (year == null || days == null) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_YEAR_DAYS_INVALID.of();
        }
        return new AttendanceLeaveSchemaView.YearDays(year, days);
    }

    private void requireValidYearDay(AttendanceLeaveSchemaView.YearDays day, LocalDate start,
            LocalDate end, Set<Integer> seen) {
        boolean inRange = day.year() >= start.getYear() && day.year() <= end.getYear();
        boolean daysValid = day.days().signum() >= 0
                && day.days().compareTo(BigDecimal.valueOf(AttendanceLeaveSchemaConstants.YEAR_DAYS_MAX)) <= 0
                && day.days().remainder(AttendanceLeaveSchemaConstants.YEAR_DAYS_STEP).signum() == 0;
        if (!inRange || !seen.add(day.year()) || !daysValid) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_YEAR_DAYS_INVALID.of();
        }
    }

    private List<Long> parseEmployees(List<String> rawIds, AttendanceLeaveSchemaEntity existing) {
        if (rawIds == null || rawIds.isEmpty()) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_EMPLOYEE_INVALID.of("至少选择一名员工");
        }
        Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> rows = employeeRowsById();
        Set<Long> retained = retainedEmployeeIds(existing);
        Set<Long> out = new LinkedHashSet<>();
        for (String raw : rawIds) {
            out.add(parseEmployeeId(raw, rows, retained));
        }
        return new ArrayList<>(out);
    }

    private Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employeeRowsById() {
        return employeeSource.activeEmployees().stream()
                .collect(Collectors.toMap(AttendanceEmployeeRefMapper.EmployeeRow::employeeId,
                        row -> row, (a, b) -> a));
    }

    private static Set<Long> retainedEmployeeIds(AttendanceLeaveSchemaEntity existing) {
        return existing == null ? Set.of()
                : new HashSet<>(AttendanceSchemaAssignParser.parseEmployeeIds(existing.getEmployeeIds()));
    }

    private Long parseEmployeeId(String raw,
            Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> rows, Set<Long> retained) {
        Long id = OrgIdUtils.parseOrNull(raw);
        AttendanceEmployeeRefMapper.EmployeeRow row = id == null ? null : rows.get(id);
        if (row == null) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_EMPLOYEE_INVALID.of("员工不存在或参数非法");
        }
        if (!onDuty(row.workStatus()) && !retained.contains(id)) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_EMPLOYEE_INVALID.of(
                    "员工「" + OaTexts.text(row.empName()) + "」非在职，不能新增分配");
        }
        return id;
    }

    private static boolean onDuty(int workStatus) {
        return workStatus >= AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                && workStatus <= AttendanceConstants.EMPLOYEE_ON_DUTY_MAX;
    }

    private static boolean isAnnual(Integer leaveType) {
        return Integer.valueOf(AttendanceLeaveTypeEnum.ANNUAL.code()).equals(leaveType);
    }

    /** 非年假分配归一化结果 */
    public record AssignSpec(
            LocalDate startDate,
            LocalDate endDate,
            List<Long> employeeIds,
            List<AttendanceLeaveSchemaView.YearDays> yearDays) {
    }

    private record Conflict(Long employeeId, Integer year, AttendanceLeaveSchemaEntity other) {
    }
}