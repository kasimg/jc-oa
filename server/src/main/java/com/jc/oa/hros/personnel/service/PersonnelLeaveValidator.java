package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.dto.LeaveApplyRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.enums.LeaveReasonEnum;
import com.jc.oa.hros.personnel.enums.LeaveTypeEnum;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 离职流规则闸 (红线 I 节 24: 多行规则判断外置): 在职态/单据位/值域/日期闸/调岗互斥。
 * 错误出口全走 PersonnelErrorCode, 闸序与原 service 方法体内判断顺序一致。
 */
@Component
@RequiredArgsConstructor
public class PersonnelLeaveValidator {

    private final PersonnelEmployeeQueryService queryService;

    /** 发起离职闸: 在职态只收 1/2 + 无待确认离职单 + 无在途调岗 */
    public void checkApply(PersonnelEmployeeEntity employee) {
        WorkStatusEnum status = WorkStatusEnum.ofCode(employee.getWorkStatus());
        if (status != WorkStatusEnum.PROBATION && status != WorkStatusEnum.FORMAL) {
            throw PersonnelErrorCode.STATUS_NOT_ALLOWED.of(WorkStatusEnum.textOf(employee.getWorkStatus()));
        }
        if (queryService.hasPendingLeave(employee.getId())) {
            throw PersonnelErrorCode.LEAVE_DUPLICATE.of();
        }
        if (queryService.hasPendingTransfer(employee.getId())) {
            throw PersonnelErrorCode.LEAVE_BLOCKED_BY_TRANSFER.of();
        }
    }

    /** 单据待确认位闸 (调整/确认共用): 已撤销 PER-1027, 已确认 PER-1025 */
    public void checkEditable(PersonnelLeaveEntity slip) {
        if (slip.getConfirmStatus() == PersonnelConstants.LEAVE_CANCELLED) {
            throw PersonnelErrorCode.LEAVE_CANCELLED.of();
        }
        if (slip.getConfirmStatus() == PersonnelConstants.LEAVE_CONFIRMED) {
            throw PersonnelErrorCode.LEAVE_ALREADY_CONFIRMED.of();
        }
    }

    /** 调整离职信息值域闸: 假别必填; 原因类别选填, 非空才校验 (刀⑤ D36) */
    public void checkUpdateEnums(Integer leaveType, Integer leaveReason) {
        if (!LeaveTypeEnum.valid(leaveType)) {
            throw PersonnelErrorCode.LEAVE_TYPE_INVALID.of();
        }
        if (leaveReason != null && !LeaveReasonEnum.valid(leaveReason)) {
            throw PersonnelErrorCode.LEAVE_REASON_INVALID.of(OaTexts.text(leaveReason));
        }
    }

    /** 人事「发起离职」入口闸 (刀⑤ D30): 只许被动五类 + 原因类别必填 (类别合法性由工厂非空校验) */
    public void checkHrApply(LeaveApplyRequest req) {
        checkHrPassiveType(req.leaveType());
        if (req.leaveReason() == null) {
            throw PersonnelErrorCode.LEAVE_HR_REASON_REQUIRED.of();
        }
    }

    /** 人事批量离职同规: 不允许代发主动离职 (D28/D30) */
    public void checkHrPassiveType(Integer leaveType) {
        if (!LeaveTypeEnum.passiveValid(leaveType)) {
            throw PersonnelErrorCode.LEAVE_HR_PASSIVE_ONLY.of();
        }
    }

    /** 离职日闸: 不早于入职日 (发起/调整共用) */
    public void checkLeaveDate(PersonnelEmployeeEntity employee, LocalDate leaveDate) {
        if (employee.getHireDate() != null && leaveDate.isBefore(employee.getHireDate())) {
            throw PersonnelErrorCode.LEAVE_DATE_BEFORE_HIRE.of();
        }
    }

    /** 确认离职闸: 员工态只收 3/4 + 离职日已到 (未到显式报 PER-1026) */
    public void checkConfirm(PersonnelLeaveEntity slip, WorkStatusEnum status) {
        if (status != WorkStatusEnum.PRE_LEAVE && status != WorkStatusEnum.LEFT) {
            throw PersonnelErrorCode.STATUS_NOT_ALLOWED.of(WorkStatusEnum.textOf(status.code()));
        }
        if (slip.getLeaveDate().isAfter(OaTime.today())) {
            throw PersonnelErrorCode.LEAVE_DATE_NOT_REACHED.of(slip.getLeaveDate());
        }
    }

    /** 撤销离职目标态闸: 只收 1 (试用) / 2 (正式) */
    public void checkRevokeTarget(Integer target) {
        if (target == null || (target != WorkStatusEnum.PROBATION.code()
                && target != WorkStatusEnum.FORMAL.code())) {
            throw PersonnelErrorCode.LEAVE_REVOKE_STATUS_INVALID.of();
        }
    }
}
