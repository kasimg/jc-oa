package com.jc.oa.settle.dto;

/** 财务确认 (契约 §2 /bill-finance-confirm, billFinanceConfirm): id* pass? note? ——
 * /F78③ 扩 pass/note (驳回 → 已驳回、意见必填); pass 缺省 true 向后兼容旧调用。
 */
public record SettleBillConfirmRequest(String id, Boolean pass, String note) {
}
