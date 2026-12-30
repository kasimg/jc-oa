package com.jc.oa.hros.approval.dto;

/**
 * 已处理分页行 = 单据行 + 我在那一张上的节点动作 (原站「我审批过」列表带当时意见)。
 * 同人同单多节点 (链上重复指派) 时每节点一行, 各出各的动作。
 */
public record ApprovalHandledRowView(
        ApprovalFormView form,
        Integer action,
        String actionText,
        String comment,
        String actedAt) {
}
