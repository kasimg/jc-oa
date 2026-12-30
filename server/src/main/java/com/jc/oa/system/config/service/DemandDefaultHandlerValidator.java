package com.jc.oa.system.config.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.auth.service.PermissionService;
import com.jc.oa.system.config.SysConfigErrorCode;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 需求默认受理人校验闸 (系统配置写端点规则外置): 目标必须是启用状态的管理员账号
 * (未删/启用/内部账号 + admin 角色); 非数字/不存在/停用/非管理员同拒 SYS-0068。
 */
@Component
@RequiredArgsConstructor
public class DemandDefaultHandlerValidator {

    private static final int USER_TYPE_INTERNAL = 0;

    private final SysUserMapper userMapper;
    private final PermissionService permissionService;

    /** 校验并回规范化 id 字符串; 非启用管理员一律 SYS-0068 (带原值) */
    public String checkUserId(String rawUserId) {
        String raw = OaTexts.trim(rawUserId);
        Long id = OaTexts.longOr(raw, null);
        SysUserEntity user = id == null ? null : userMapper.selectById(id);
        if (!isEnabledInternal(user) || !permissionService.roleKeysOf(id).contains(SystemConstants.ADMIN)) {
            throw SysConfigErrorCode.DEMAND_DEFAULT_HANDLER_INVALID.of(raw);
        }
        return String.valueOf(id);
    }

    private static boolean isEnabledInternal(SysUserEntity user) {
        return user != null
                && Integer.valueOf(SystemConstants.USER_STATUS_ENABLED).equals(user.getStatus())
                && Integer.valueOf(USER_TYPE_INTERNAL).equals(user.getUserType());
    }
}
