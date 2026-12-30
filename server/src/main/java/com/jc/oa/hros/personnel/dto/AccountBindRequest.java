package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 登录账号绑定请求 (2026-11-01 缺陷 F8): employeeId = 员工行, userId = 目标 sys_user id。
 */
public record AccountBindRequest(
        @NotNull Long employeeId,
        @NotNull Long userId) {
}
