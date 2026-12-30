package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 登录账号解绑请求 (2026-11-01 缺陷 F8): employeeId = 员工行; 解绑 = 清 sys_user_id。
 */
public record AccountUnbindRequest(
        @NotNull Long employeeId) {
}
