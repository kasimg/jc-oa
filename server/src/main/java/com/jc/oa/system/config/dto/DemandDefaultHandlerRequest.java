package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 需求默认受理人保存入参 (系统设置): 只收一名启用状态的管理员账号 (sys_user.id 字符串),
 * 服务端二次校验管理员角色与启用状态。
 */
public record DemandDefaultHandlerRequest(
        @NotBlank(message = "默认受理人不能为空") String userId) {
}
