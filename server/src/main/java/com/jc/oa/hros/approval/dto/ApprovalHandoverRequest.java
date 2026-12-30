package com.jc.oa.hros.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 审批交接请求 (V158 流程交接: from 名下在途未处理行 + 当前指针整体换 to; 同人拒 APR-1087)。 */
public record ApprovalHandoverRequest(
        @NotBlank(message = "交接人为必填") @Size(max = 20, message = "交接人 id 过长") String fromUserId,
        @NotBlank(message = "接收人为必填") @Size(max = 20, message = "接收人 id 过长") String toUserId) {
}
