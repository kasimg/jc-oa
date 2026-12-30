package com.jc.oa.hros.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/approval/customtype/delete 请求体 (本刀): 删除守卫 = 该型已有审批单拒删
 * (APR-1096), 引导走停用。
 */
public record ApprovalCustomTypeDeleteRequest(
        @NotBlank(message = "类型 id 为必填") @Size(max = 20, message = "类型 id 过长") String id) {
}
