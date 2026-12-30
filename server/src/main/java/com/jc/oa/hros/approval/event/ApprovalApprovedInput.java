package com.jc.oa.hros.approval.event;

import java.math.BigDecimal;

/**
 * 审批单据整单通过事件载体 (V145; 后缀 Input 对齐 NamingGate 词表 —— 回写监听器的输入载荷): ApprovalWriteService 在终局「已通过」分支同事务发布,
 * 消费方 (attendance 回写监听器) @EventListener 同事务消费 —— 监听失败整体回滚
 * (照 org→personnel 同步事件先例, 不做异步消息)。
 * ext 为单据扩展字段 JSON 原文 (补卡: workDate/punchType/stageNo/punchedAt;
 * 出差·外出: place), 消费方按类型自行解析 (OaJsonb)。
 * applicantName 为发起时显示名快照 (V168 资产五型落账 who 语义, 照 flow 钩子
 * initiatorName 先例; 消费方不需要再反查 sys_user)。
 */
public record ApprovalApprovedInput(
        Long formId,
        Integer formType,
        Long applicantUserId,
        Integer leaveType,
        Integer startSlot,
        Integer endSlot,
        String startDate,
        String endDate,
        BigDecimal durationHours,
        String ext,
        String applicantName) {
}
