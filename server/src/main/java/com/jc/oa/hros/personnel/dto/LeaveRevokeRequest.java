package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/personnel/leave/revoke 请求体 (原站 leave_revoke 口径:
 * id = 员工 id, workStatus = 撤销后回到的在职状态 1 试用 / 2 正式)。
 */
public record LeaveRevokeRequest(
        @NotBlank(message = "员工 id 为必填") String id,
        @NotNull(message = "目标状态为必填") Integer workStatus) {
}
