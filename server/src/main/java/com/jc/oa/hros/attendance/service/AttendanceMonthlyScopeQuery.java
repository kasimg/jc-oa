package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 在册口径读服务 (方案 v2 实施口径; D10/D25/D26/D27 共用单源):
 * 组内「在职 (work_status 1~3), 或已确认离职最后工作日 ≥ 该月 1 号」的人。
 * 离职最后工作日口径经 {@link AttendanceQueryService#allEmployeeRows()} 合并人事窗口
 * (AttendanceEmployeeSource → PersonnelLeaveDateQuery), 本类只做组内筛选, 不重复取数。
 * 封账前置/全组重算目标/单人重算零行判定三处共用, 禁止各写一份口径。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceMonthlyScopeQuery {

    /** 在册成员行 (onDuty = 在职; false = 当月离职且最后工作日在月内/月末后) */
    public record ScopeMember(long employeeId, String employeeName, boolean onDuty) {
    }

    private final AttendanceQueryService queryService;
    private final AttendancePeriodService periodService;

    /** 组内在册口径成员 (员工 id 升序沿用组成员行序; 空组 = 空表) */
    public List<ScopeMember> membersInScope(Long groupId, YearMonth ym) {
        Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> rows = employeeRows();
        AttendanceGroupEntity group = queryService.findGroupOrNull(groupId);
        LocalDate periodStart = periodService.ofGroup(group, ym).start();
        return queryService.membersOf(groupId).stream()
                .map(AttendanceGroupMemberEntity::getEmployeeId)
                .map(rows::get)
                .filter(row -> row != null && inScope(row, periodStart))
                .map(row -> new ScopeMember(row.employeeId(), row.empName(), onDuty(row)))
                .toList();
    }

    /** 员工当前所在组是否在册口径内 (无组/组内查无/早于月首离职 = false) */
    public boolean inScope(Long employeeId, YearMonth ym) {
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employeeId);
        if (member == null) {
            return false;
        }
        AttendanceGroupEntity group = queryService.findGroupOrNull(member.getGroupId());
        LocalDate periodStart = periodService.ofGroup(group, ym).start();
        AttendanceEmployeeRefMapper.EmployeeRow row = employeeRows().get(employeeId);
        return row != null && inScope(row, periodStart);
    }

    private Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employeeRows() {
        return queryService.allEmployeeRows().stream().collect(Collectors.toMap(
                AttendanceEmployeeRefMapper.EmployeeRow::employeeId, row -> row, (a, b) -> a));
    }

    private static boolean inScope(AttendanceEmployeeRefMapper.EmployeeRow row, LocalDate periodStart) {
        return onDuty(row) || (row.leaveDate() != null && !row.leaveDate().isBefore(periodStart));
    }

    private static boolean onDuty(AttendanceEmployeeRefMapper.EmployeeRow row) {
        return row.workStatus() >= AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                && row.workStatus() <= AttendanceConstants.EMPLOYEE_ON_DUTY_MAX;
    }
}