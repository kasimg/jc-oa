package com.jc.oa.kbfile.dto;

import java.util.List;

/**
 * GET /api/kbfile/assign-options 行体 (2026-12-22 规章制度权限改造):
 * roles = 全部启用角色 (含预置与自定义); members = 用户的直接启用角色映射
 * (前端按部门收窄角色/员工候选与 AND 判定提示共用)。
 */
public record KbFileAssignOptionsView(List<RoleOption> roles, List<MemberRoles> members) {

    /** 启用角色选项 */
    public record RoleOption(Long id, String name) {
    }

    /** 用户 → 直接启用角色 id 集 */
    public record MemberRoles(Long userId, List<Long> roleIds) {
    }
}