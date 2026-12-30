package com.jc.oa.hros.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * POST /api/approval/form/resubmit 请求体 (驳回单重新提交, V162)。
 * 仅发起人 (APR-1091) + 仅「已驳回」终局单 (APR-1092); formType 不收 —— 按旧单类型
 * 原样重走发起链路 (路由按当前配置现解析), 新单 resubmit_from_id 指回旧单, 旧单留痕保留。
 * 其余字段面同 {@link ApprovalApplyRequest} (链长/请假扩展/金额同口径)。
 */
public record ApprovalResubmitRequest(
        @NotBlank(message = "单据 id 为必填") @Size(max = 20, message = "单据 id 过长") String id,
        @Size(max = 10, message = "审批链至多 10 级")
        List<String> approverUserIds,
        /** 单人节点发起选定 (同 apply; 重提按当前流程配置现解析, 节点口径同源) */
        @Size(max = 10, message = "单人节点至多 10 个")
        List<String> singleUserIds,
        @NotBlank(message = "申请事由为必填") @Size(max = 500, message = "申请事由过长") String reason,
        @NotBlank(message = "开始日期为必填") @Size(max = 20, message = "开始日期过长") String startDate,
        @Size(max = 20, message = "结束日期过长") String endDate,
        Integer leaveType,
        Integer startSlot,
        Integer endSlot,
        @Size(max = 20, message = "抄送人至多 20 人")
        List<String> ccUserIds,
        @Size(max = 2000, message = "扩展字段过长") String ext,
        BigDecimal amount,
        @Size(max = 10, message = "附件至多 10 个")
        List<ApprovalApplyRequest.AttachmentInput> attachments) {
}
