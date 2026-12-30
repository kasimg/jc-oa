package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.personnel.service.PersonnelLeaveDateQuery;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤员工投影合并源 (数据域清欠期② K 型收编, 2026-11-07): 原 AttendanceEmployeeRefMapper
 * 两条投影里的「已确认离职单最早最后工作日」相关子查询是人事口径, SQL 已迁人事域
 * {@link PersonnelLeaveDateQuery} 窗口; 本源把基础投影与窗口出数合并出原
 * {@link AttendanceEmployeeRefMapper.EmployeeRow} 语义 (leaveDate 由窗口补, 无已确认离职单
 * = null 不截断), 消费方注入本源替代原 mapper。考勤域消费: 身份闸
 * (AttendanceQueryService/CheckinQueryService —— checkin 直调 = 19e 直调形态,
 * FACADE_ALLOWLIST 包3 段登记)/全量名拼/配给 runner/回写桥接。只读, 禁写。
 */
@Component
@RequiredArgsConstructor
public class AttendanceEmployeeSource {

    private final AttendanceEmployeeRefMapper employeeRefMapper;
    private final PersonnelLeaveDateQuery personnelLeaveDateQuery;

    /**
     * 全部未删员工行 (原 activeEmployees 语义: leaveDate = 已确认离职单最早最后工作日,
     * 无已确认单 = null)。
     */
    @Transactional(readOnly = true)
    public List<AttendanceEmployeeRefMapper.EmployeeRow> activeEmployees() {
        Map<Long, LocalDate> lastWorkDays = personnelLeaveDateQuery.confirmedLastWorkDays().stream()
                .collect(Collectors.toMap(PersonnelLeaveDateQuery.LastWorkDayRow::employeeId,
                        PersonnelLeaveDateQuery.LastWorkDayRow::leaveDate, (a, b) -> a));
        return employeeRefMapper.employeeBaseRows().stream()
                .map(r -> new AttendanceEmployeeRefMapper.EmployeeRow(r.employeeId(), r.empName(),
                        r.departmentId(), r.workStatus(), r.sysUserId(), r.hireDate(),
                        lastWorkDays.get(r.employeeId())))
                .toList();
    }

    /**
     * 按登录账号反查绑定员工行 (原 findBySysUserId 语义: null = 未绑定;
     * 脏数据兜底 id 最小一行由 mapper order by + limit 1 保留)。
     */
    @Transactional(readOnly = true)
    public AttendanceEmployeeRefMapper.EmployeeRow findBySysUserId(long sysUserId) {
        AttendanceEmployeeRefMapper.EmployeeBaseRow base =
                employeeRefMapper.employeeBaseBySysUserId(sysUserId);
        if (base == null) {
            return null;
        }
        return new AttendanceEmployeeRefMapper.EmployeeRow(base.employeeId(), base.empName(),
                base.departmentId(), base.workStatus(), base.sysUserId(), base.hireDate(),
                personnelLeaveDateQuery.confirmedLastWorkDayOf(base.employeeId()));
    }
}
