package com.jc.oa.hros.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/approval/form/approve 请求体 (同意当前节点)。
 * comment 可空 (原站同意可只签名不留言; 一期无签名); 动作恒打在单据当前节点上,
 * 节点 id 不由前端传 (防越位审批, 见 WriteService 指针口径)。
 */
public record ApprovalActRequest(
        @NotBlank(message = "单据 id 为必填") @Size(max = 20, message = "单据 id 过长") String id,
        @Size(max = 500, message = "审批意见过长") String comment) {
}
