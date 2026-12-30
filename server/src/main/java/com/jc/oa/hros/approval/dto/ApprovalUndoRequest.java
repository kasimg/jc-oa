package com.jc.oa.hros.approval.dto;

import com.jc.oa.hros.approval.ApprovalConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/approval/form/undo 请求体 (发起人撤销)。
 * 仅发起人 + 仅审批中 + 未审前 (任一节点已有动作 = APR-1041 拒, 自研收紧口径);
 * 撤销原因 ≤50 字对齐原站校验 (一期可空, 通过后撤销/撤销留痕扩展态不做)。
 */
public record ApprovalUndoRequest(
        @NotBlank(message = "单据 id 为必填") @Size(max = 20, message = "单据 id 过长") String id,
        @Size(max = ApprovalConstants.UNDO_REASON_MAX_LEN, message = "撤销原因过长") String reason) {
}
