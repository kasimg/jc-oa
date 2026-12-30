package com.jc.oa.hros.approval.event;

/**
 * 审批单据整单驳回事件载体 (V159; 与 {@link ApprovalApprovedInput} 同通道对偶):
 * ApprovalWriteService 驳回终局分支同事务发布, 消费方 (薪酬发放批回写 2→4、刀3 报销回写)
 * @TransactionalEventListener 同事务消费 —— 监听失败整体回滚。
 * comment 为驳回意见 (刀3 载荷扩: 引擎驳回意见必填, 消费方落 reject_note 免默认词)。
 */
public record ApprovalRejectedInput(
        Long formId,
        Integer formType,
        Long applicantUserId,
        String ext,
        String comment) {
}
