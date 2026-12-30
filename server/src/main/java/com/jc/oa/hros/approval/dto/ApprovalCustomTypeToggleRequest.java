package com.jc.oa.hros.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/approval/customtype/toggle 请求体 (本刀): 停用 = 不可再发起, 存量单不受影响。
 */
public record ApprovalCustomTypeToggleRequest(
        @NotBlank(message = "类型 id 为必填") @Size(max = 20, message = "类型 id 过长") String id,
        @NotNull(message = "启用位为必填") Boolean enabled) {
}
