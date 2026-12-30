package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 日级调整闸组件 (刀 E 设计定案 21⑥; 多行规则外置, 红线 I-24): 四闸中「组封账锁
 * (月锁闸单源 {@link AttendanceMonthLockValidator}) + 员工在册/在职 + 排班制组闸」在此收口,
 * 理由必填为单行判断也一并入组件 —— Facade 方法体只留「闸 + 落行 + 触发重算」。
 * 员工闸与排班制组闸语义同 {@code AttendanceScheduleWriteService.requireEmployee/requireScheduledGroup}
 * (private 不跨类; 两份可容忍, 收敛随触达另刀)。
 */
@Component
@RequiredArgsConstructor
public class AttendanceDayAdjustValidator {

    private final AttendanceQueryService queryService;
    private final AttendanceMonthLockValidator monthLock;

    /** 理由必填闸 (ATT-1097; 审批回写传单据事由) */
    public void requireReason(String reason) {
        if (!OaTexts.hasText(reason)) {
            throw AttendanceErrorCode.ADJUST_REASON_REQUIRED.of();
        }
    }

    /**
     * 员工闸 + 月锁闸 (在册 ATT-1010 / 非在职 ATT-1079 / 员工当前组该月已封账 ATT-1082)。
     * date 与同日成对传 (调整层单日语义); 返回员工名供 Facade 留痕使用。
     */
    public String requireAdjustable(Long employeeId, LocalDate date) {
        EmployeeRow row = queryService.allEmployeeRows().stream()
                .filter(r -> employeeId.equals(r.employeeId()))
                .findFirst().orElse(null);
        if (row == null) {
            throw AttendanceErrorCode.EMPLOYEE_NOT_FOUND.of(String.valueOf(employeeId));
        }
        if (row.workStatus() < AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                || row.workStatus() > AttendanceConstants.EMPLOYEE_ON_DUTY_MAX) {
            throw AttendanceErrorCode.EMPLOYEE_NOT_ON_DUTY.of(row.empName());
        }
        monthLock.requireOpen(employeeId, row.empName(), date, date);
        return row.empName();
    }

    /** 排班制组闸 (ATT-1077; 排班层 approval 通道用, manual 通道由 setSchedule 自带同闸) */
    public Long requireScheduledGroup(Long employeeId) {
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employeeId);
        AttendanceGroupEntity group = AttendanceErrorCode.EMPLOYEE_NO_GROUP.require(
                member == null ? null : queryService.findGroupOrNull(member.getGroupId()));
        if (!Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code()).equals(group.getAttendanceType())) {
            throw AttendanceErrorCode.SCHEDULE_GROUP_TYPE_INVALID.of(OaTexts.text(group.getName()));
        }
        return group.getId();
    }
}
