package com.jc.oa.system.sysadmin.service;

import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.sysadmin.SysadminErrorCode;
import org.springframework.stereotype.Component;

/**
 * 岗位对应角色映射校验 (刀2 联动 2026-11-01, 红线 I 节 24 外置): 角色存在性由
 * {@code SysadminRoleQuery.requireByKey} 先行 (SYS-0107), 本件只管映射资格两条红线。
 */
@Component
public class PostRoleLinkValidator {

    /** 预置角色不可映射 (SYS-0119: 管理员/供应商随岗位批量换绑 = 授权面旁路); 停用角色不可映射 (SYS-0120) */
    public void requireMappable(SysRoleEntity role) {
        if (Boolean.TRUE.equals(role.getIsPreset())) {
            throw SysadminErrorCode.POST_ROLE_PRESET.of();
        }
        if (role.getStatus() != null && role.getStatus() != 0) {
            throw SysadminErrorCode.POST_ROLE_DISABLED.of();
        }
    }
}
