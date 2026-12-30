package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 修改重提 (契约 §2 /resubmit, resubmitApply): id* + 本轮修改的表头与明细 + attachments
 * (null = 原附件不动; 非 null 覆盖落库); 整批重提用 items 按行带各自修改 (id = 申请单号)。
 * 修改字段全缺省 = 只重走状态 (兼容旧客户端)。
 */
public record SettleResubmitRequest(String id, String month, String payMonth, String payer, String way,
        String note, List<SettleLineRequest> lines, List<SettleAttachRequest> attachments,
        List<SettleResubmitItemRequest> items) {
}