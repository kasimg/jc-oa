package com.jc.oa.system.sysadmin.service;

import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import com.jc.oa.system.sysadmin.SysadminErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 账号停启校验 (审批完结联动刀 2026-11-04, 红线 I 节 24 外置): 账号存在性闸
 * (SYS-0106) —— 人事联动只传 userId, 加载与存在闸收在本件, 写动作归
 * {@link SysUserStatusWriteService}。
 */
@Component
@RequiredArgsConstructor
public class SysUserStatusValidator {

    private final SysUserMapper sysUserMapper;

    /** 账号须存在 (SYS-0106); 联动路径 userId 来自员工档案桥接, 被删 = 数据异常显式拒 */
    public SysUserEntity requireUser(long userId) {
        SysUserEntity user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw SysadminErrorCode.USER_NOT_FOUND.of();
        }
        return user;
    }
}
