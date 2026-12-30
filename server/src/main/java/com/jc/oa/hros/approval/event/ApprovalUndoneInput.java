package com.jc.oa.hros.approval.event;

/**
 * 审批单撤销事件载体 (刀2 五时点事件): 仅发起人未审前撤销 (APR-1040/1041) 终局分支
 * 同事务发布; 当下无覆写消费方 (Handler.onUndone 默认空, 分发静默) ——
 * 监听失败整体回滚。
 */
public record ApprovalUndoneInput(
        Long formId,
        Integer formType,
        Long applicantUserId,
        String ext) {
}
