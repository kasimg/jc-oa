package com.jc.oa.hros.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/approval/form/reject 请求体 (驳回当前节点 → 单据终局「已驳回」)。
 * 意见必填 (写侧闸 APR-1050 与 DTO @NotBlank 双钉; 驳回即终局, 不做退回修改)。
 */
public record ApprovalRejectRequest(
        @NotBlank(message = "单据 id 为必填") @Size(max = 20, message = "单据 id 过长") String id,
        @NotBlank(message = "驳回意见为必填") @Size(max = 500, message = "审批意见过长") String comment) {
}
