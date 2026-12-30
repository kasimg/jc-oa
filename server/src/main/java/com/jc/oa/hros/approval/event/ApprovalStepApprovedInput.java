package com.jc.oa.hros.approval.event;

/**
 * 审批中间节点通过事件载体 (刀2 五时点事件): 节点完成判定的下一审批节点存在时
 * (非终局, 会签未完不在此列) ApprovalWriteService 指针推进后同事务发布,
 * seq = 刚通过的节点序; 当下无覆写消费方 (Handler.onStepApproved 默认空, 分发静默) ——
 * 监听失败整体回滚。
 */
public record ApprovalStepApprovedInput(
        Long formId,
        Integer formType,
        Long applicantUserId,
        Integer seq,
        String ext) {
}
