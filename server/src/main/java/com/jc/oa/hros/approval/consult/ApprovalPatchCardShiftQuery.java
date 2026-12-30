package com.jc.oa.hros.approval.consult;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 补卡排班咨询端口 (2026-11-07 补卡排班带出刀): approval 定义接口, attendance 薄适配实现
 * (照 {@code ApprovalAttendancePropsQuery} 手法, 只读不牵写服务防 bean 环) —— 补卡时刻语义
 * 是考勤口径 (当日排班的上下班时刻, 与日结判罚同源 AttendanceCalendarService.workShiftFor),
 * 审批发起链经端口消费, approval 不 import attendance 类, 域间无环。
 */
public interface ApprovalPatchCardShiftQuery {

    /** 申请人某日排班上下班时刻 (null = 未挂组/休息班/当日未排班 —— 与日结清行同判;
     *  入参 = 申请人 sys_user id, 照 {@code ApprovalLeaveDurationQuery} 口径由实现域映射员工) */
    ShiftSpan spanOf(Long sysUserId, LocalDate workDate);

    /** 排班上下班时刻对 */
    record ShiftSpan(LocalTime workStart, LocalTime workEnd) {
    }
}
