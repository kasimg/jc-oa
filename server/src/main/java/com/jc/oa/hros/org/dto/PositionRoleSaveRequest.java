package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 岗位对应角色保存请求 (刀2 联动 2026-11-01, POST /api/org/position/role):
 * positionId 必填; roleKey 空 = 清映射 (「无」) —— 角色以 role_key 递交,
 * 与 sysadmin 账号面换绑 (rebindRole) 同词。
 */
public record PositionRoleSaveRequest(
        @NotNull Long positionId,
        String roleKey) {
}
