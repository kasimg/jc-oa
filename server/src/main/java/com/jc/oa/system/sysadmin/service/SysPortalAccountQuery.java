package com.jc.oa.system.sysadmin.service;

import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 供应商门户账号只读窗口 (2026-11-07 域边界从严刀期3包G): sys_user 账号启用码口径的
 * 单源开口 —— 消费域 supplier 登录闸经此判「账号是否启用」, 不再 import system 常量。
 * 与 {@link SysPortalAccountWriteService} 同域配套 (读写分窗), 只读, 禁写。
 */
@Service
@RequiredArgsConstructor
public class SysPortalAccountQuery {

    private final SysUserMapper sysUserMapper;

    /** 账号是否启用 (sys_user.status = 0 启用码单源 SystemConstants.USER_STATUS_ENABLED;
     *  查无/状态 null 一律非启用, 保守拒) */
    @Transactional(readOnly = true)
    public boolean enabledOf(long sysUserId) {
        SysUserEntity user = sysUserMapper.selectById(sysUserId);
        return user != null && Integer.valueOf(SystemConstants.USER_STATUS_ENABLED).equals(user.getStatus());
    }
}
