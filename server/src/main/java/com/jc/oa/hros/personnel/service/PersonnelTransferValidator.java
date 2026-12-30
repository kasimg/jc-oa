package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelTransferEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import java.time.LocalDate;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 异动写规则闸 (红线 I 节 24: 多行规则判断外置): 在职态/在途唯一位/单据位/值变化/生效日/引用存在性。
 * 错误出口全走 PersonnelErrorCode, 闸序与原 service 方法体内判断顺序一致。
 * 部门/岗位引用存在性走 PersonnelRefMapper exists 投影 (2026-11-07 数据域清欠期②收编)。
 */
@Component
@RequiredArgsConstructor
public class PersonnelTransferValidator {

    private final PersonnelEmployeeQueryService queryService;
    private final PersonnelRefMapper refMapper;

    /** 发起异动闸: 在职态只收 1/2 + 无在途异动单 */
    public void checkApply(PersonnelEmployeeEntity employee) {
        WorkStatusEnum status = WorkStatusEnum.ofCode(employee.getWorkStatus());
        if (status != WorkStatusEnum.PROBATION && status != WorkStatusEnum.FORMAL) {
            throw PersonnelErrorCode.STATUS_NOT_ALLOWED.of(WorkStatusEnum.textOf(employee.getWorkStatus()));
        }
        if (queryService.hasPendingTransfer(employee.getId())) {
            throw PersonnelErrorCode.TRANSFER_PENDING_EXISTS.of();
        }
    }

    /** 确认生效单据位闸: 已撤销不可再确认 (PER-1048), 已生效不可重复确认 (PER-1044) */
    public void checkConfirmable(PersonnelTransferEntity slip) {
        if (slip.getStatus() == PersonnelConstants.TRANSFER_CANCELLED) {
            throw PersonnelErrorCode.TRANSFER_CANCELLED.of();
        }
        if (slip.getStatus() == PersonnelConstants.TRANSFER_EFFECTIVE) {
            throw PersonnelErrorCode.TRANSFER_ALREADY_EFFECTIVE.of();
        }
    }

    /** 撤销闸: 已生效单不可撤 (PER-1049) */
    public void checkCancellable(PersonnelTransferEntity slip) {
        if (slip.getStatus() == PersonnelConstants.TRANSFER_EFFECTIVE) {
            throw PersonnelErrorCode.TRANSFER_CANCEL_EFFECTIVE.of();
        }
    }

    /** 新旧任职值闸: 全同 (未传 = 保持原值) 即 PER-1046 */
    public void checkTargetChanged(PersonnelEmployeeEntity employee, Long newDepartmentId,
            Long newPositionId) {
        Long targetDepartment = newDepartmentId == null
                ? employee.getDepartmentId() : newDepartmentId;
        Long targetPosition = newPositionId == null ? employee.getPositionId() : newPositionId;
        if (Objects.equals(targetDepartment, employee.getDepartmentId())
                && Objects.equals(targetPosition, employee.getPositionId())) {
            throw PersonnelErrorCode.TRANSFER_NO_CHANGE.of();
        }
    }

    /** 生效日闸: 不得早于入职日 (无入职日免查, PER-1047) */
    public void checkEffectiveDate(PersonnelEmployeeEntity employee, LocalDate effectiveDate) {
        if (employee.getHireDate() != null && !effectiveDate.isAfter(employee.getHireDate())) {
            throw PersonnelErrorCode.TRANSFER_DATE_BEFORE_HIRE.of(OaTime.DATE.format(effectiveDate));
        }
    }

    /** 部门引用闸: 传了非法值 = PER-1010 (口径同员工 save) */
    public void checkDepartmentRef(Long deptId) {
        if (deptId == null || !refMapper.existsDepartment(deptId)) {
            throw PersonnelErrorCode.DEPARTMENT_NOT_FOUND.of();
        }
    }

    /** 岗位引用闸 (同 PER-1011 口径) */
    public void checkPositionRef(Long posId) {
        if (posId == null || !refMapper.existsPosition(posId)) {
            throw PersonnelErrorCode.POSITION_NOT_FOUND.of();
        }
    }
}
