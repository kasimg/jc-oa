package com.jc.oa.hros.approval.dto;

/**
 * 审批链节点视图 (详情轨迹行; V145 扩节点种类 nodeKind 1审批/2抄送 与签批方式文案)。
 */
public record ApprovalStepView(
        Long id,
        Integer seq,
        Long approverUserId,
        String approverName,
        Integer action,
        String actionText,
        String comment,
        String actedAt,
        Integer nodeKind,
        String signModeText) {
}
