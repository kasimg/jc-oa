package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 发起结算申请 (契约 §2 /create, ProjSettleInitModal.submit): proj* sup* month* payMonth*
 * payer? way lines[] note? asDraft —— note 备注照前端 state.note (契约表格未列, 组件补齐,
 * 提交态进 PM 提交节点意见与 remark, 草稿态仅 remark)。
 * 校验在 service 手写抛 STL-000x (jakarta 注解会落 COMMON-0001, 与契约错误码冲突, 不用)。
 */
public record SettleCreateRequest(String proj, String sup, String month, String payMonth,
        String payer, String way, String note, List<SettleLineRequest> lines, Boolean asDraft,
        List<SettleAttachRequest> attachments) {
}
