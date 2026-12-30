package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.approval.consult.ApprovalPatchCardShiftQuery;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.service.support.AttendanceEmployeeSource;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 补卡排班适配 (2026-11-07 补卡排班带出刀): 实现 approval 域端口
 * {@link ApprovalPatchCardShiftQuery}, 申请人 sys_user id 经
 * {@link AttendanceEmployeeSource#findBySysUserId} 映射员工 (照
 * {@code AttendanceLeaveDurationQuery#employeeIdOf} 手法), 再委托
 * {@link AttendanceQueryService#groupOfEmployee} + {@link AttendanceCalendarService#workShiftFor}
 * —— 补卡时刻与日结判罚同源 (当天班次锚), 休息班/未排班折 null 由发起口 APR-1128 拒。
 * 照 {@code AttendanceApprovalPropsQuery} 手法: 只读薄适配不牵写服务防 bean 环。
 */
@Service
@RequiredArgsConstructor
public class AttendanceApprovalPatchCardShiftQuery implements ApprovalPatchCardShiftQuery {

    private final AttendanceEmployeeSource employeeSource;
    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;

    @Override
    public ShiftSpan spanOf(Long sysUserId, LocalDate workDate) {
        AttendanceEmployeeRefMapper.EmployeeRow row =
                sysUserId == null ? null : employeeSource.findBySysUserId(sysUserId);
        Long employeeId = row == null ? null : row.employeeId();
        if (employeeId == null) {
            return null;
        }
        AttendanceGroupEntity group = queryService.groupOfEmployee(employeeId);
        if (group == null) {
            return null;
        }
        AttendanceShiftEntity shift = calendarService.workShiftFor(group, employeeId, workDate);
        return shift == null ? null : new ShiftSpan(shift.getWorkStart(), shift.getWorkEnd());
    }
}
