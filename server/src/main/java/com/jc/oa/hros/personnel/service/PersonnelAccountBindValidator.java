package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelAccountRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 登录账号绑定规则闸 (红线 I-24 规则外置; 2026-11-01 缺陷 F8):
 * 员工须在册、目标账号须为启用的内部账号且未被其他在册员工关联; 解绑须已关联。
 * 关联列 hros_employee.sys_user_id 本域所有, 禁手点库后自助审批/门户打卡/App 打卡全链生效。
 */
@Component
@RequiredArgsConstructor
public class PersonnelAccountBindValidator {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelAccountRefMapper accountRefMapper;

    /** 在册员工闸 (绑定入口): 未删且在职 (试用/正式/待离职) = 可绑定, 否则 PER-1115 */
    public PersonnelEmployeeEntity checkEmployeeBindable(Long employeeId) {
        PersonnelEmployeeEntity employee = employeeMapper.selectById(employeeId);
        WorkStatusEnum status = employee == null ? null : WorkStatusEnum.ofCode(employee.getWorkStatus());
        if (employee == null || status == null || status == WorkStatusEnum.NOT_FILLED
                || status == WorkStatusEnum.GIVE_UP || status == WorkStatusEnum.LEFT) {
            throw PersonnelErrorCode.ACCOUNT_BIND_EMPLOYEE_INVALID.of();
        }
        return employee;
    }

    /** 绑定目标闸: 内部账号 + 启用 (PER-1113), 未被其他在册员工关联 (PER-1114); 回目标登录名 */
    public String checkBindTarget(PersonnelEmployeeEntity self, Long userId) {
        String username = PersonnelErrorCode.ACCOUNT_BIND_TARGET_INVALID.require(
                accountRefMapper.bindableUsername(userId));
        PersonnelEmployeeEntity holder = employeeMapper.selectOne(
                Wrappers.<PersonnelEmployeeEntity>lambdaQuery()
                        .eq(PersonnelEmployeeEntity::getSysUserId, userId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (holder != null && !holder.getId().equals(self.getId())
                && !Boolean.TRUE.equals(holder.getDeleted())) {
            throw PersonnelErrorCode.ACCOUNT_BIND_TAKEN.of();
        }
        return username;
    }
}
