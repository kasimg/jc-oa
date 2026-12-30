package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.hros.attendance.ApprovalAttendanceTexts;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.service.support.AttendanceWritebackSupport;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 请假 (form_type=9) 审批通过回写 handler (V146; 2026-11-01 F2/F5; V201 调休分钟账; 表单回写
 * 策略化刀自 {@code AttendanceApprovalWriteBackNotifier} 平移; V222 统一结算刀摘回写自动重算
 * —— 账务动作 (扣余额/扣分钟) 保留, 日结月报改由人事手动重算与关口兜底): 额度假种 → 扣减流水;
 * 调休假 (6) 扣分钟 = 单日 ext.hours×60 或 日历逐出勤日班次派生 min (不透支 ATT-1083,
 * 拒即整单回滚); 年假等天制 = 考勤日历逐出勤日折天 (整天 1 / 半天档 0.5, 休息日不计);
 * 非额度种无账务动作 (通过即留痕)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttendanceLeaveHandler implements ApprovalWritebackHandler {

    private final AttendanceLeaveBalanceAdjustWriteService adjustService;
    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceWritebackSupport support;
    private final AttendanceLeaveDurationQuery leaveDurationQuery;

    @Override
    public Set<Integer> supports() {
        return Set.of(ApprovalTypeEnum.LEAVE.code());
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        Long employeeId = support.employeeIdOf(event.applicantUserId());
        if (employeeId == null || OaTexts.blankToNull(event.startDate()) == null) {
            log.info(ApprovalAttendanceTexts.LOG_LEAVE_NO_BRIDGE, event.formId());
            return;
        }
        int year = LocalDate.parse(event.startDate()).getYear();
        if (event.leaveType() != null && adjustService.isBalanceTracked(event.leaveType())) {
            if (event.leaveType() == AttendanceLeaveTypeEnum.COMPENSATORY.code()) {
                int minutes = leaveMinutesOf(event, employeeId);
                if (minutes > 0) {
                    adjustService.deductMinutes(employeeId, year, minutes, event.formId(),
                            AttendanceArchiveConstants.REMARK_COMP_LEAVE_DEDUCT, null);
                }
            } else {
                BigDecimal days = leaveDaysOf(event, employeeId);
                // 0 天 (未挂组 / 区间全非出勤日) 不扣 —— 扣减闸拒 0 会连带回滚审批; B3 不透支 (ATT-1071 拒即整单回滚)
                if (days.signum() > 0) {
                    adjustService.deduct(employeeId, event.leaveType(), year, days, event.formId(),
                            ApprovalAttendanceTexts.REMARK_LEAVE_DEDUCT, false, null);
                }
            }
        }
    }

    /** 请假扣减天数: 员工现组考勤日历逐出勤日折天 (未挂组折 0 —— 扣减闸不因无组而炸) */
    private BigDecimal leaveDaysOf(ApprovalApprovedInput event, Long employeeId) {
        AttendanceGroupEntity group = groupOf(employeeId);
        if (group == null) {
            return BigDecimal.ZERO;
        }
        return calendarService.leaveDays(group, employeeId, LocalDate.parse(event.startDate()),
                LocalDate.parse(endOf(event)), event.startSlot(), event.endSlot());
    }

    /** 调休假扣减分钟: 单日带 ext.hours → hours×60; 否则日历逐出勤日班次派生 (未挂组折 0)
     *  —— 刀B 起委托精算单源 AttendanceLeaveDurationQuery.formMinutesOfEmployee */
    private int leaveMinutesOf(ApprovalApprovedInput event, Long employeeId) {
        return leaveDurationQuery.formMinutesOfEmployee(employeeId,
                LocalDate.parse(event.startDate()), LocalDate.parse(endOf(event)),
                event.startSlot(), event.endSlot(),
                AttendanceDailyMinutesQueryService.hoursOf(event.ext()));
    }

    /** 员工现组 (未挂组 null) */
    private AttendanceGroupEntity groupOf(Long employeeId) {
        var member = queryService.memberOfEmployee(employeeId);
        return member == null ? null : queryService.findGroupOrNull(member.getGroupId());
    }

    private static String endOf(ApprovalApprovedInput event) {
        return OaTexts.blankToNull(event.endDate()) == null ? event.startDate() : event.endDate();
    }
}
