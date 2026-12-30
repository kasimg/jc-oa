package com.jc.oa.hros.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/approval/form/urge 请求体 (发起人催办, V162)。
 * 仅发起人 (APR-1089) + 审批中; 当前节点未处理审批行每人一条站内信
 * (留痕即 sys_message 落库), 无人待处理 APR-1090。
 */
public record ApprovalUrgeRequest(
        @NotBlank(message = "单据 id 为必填") @Size(max = 20, message = "单据 id 过长") String id) {
}
