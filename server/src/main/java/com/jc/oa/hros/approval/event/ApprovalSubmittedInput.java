package com.jc.oa.hros.approval.event;

import java.math.BigDecimal;

/**
 * 审批单提交事件载体 (刀2 五时点事件: 与 {@link ApprovalApprovedInput} 同通道同事务形态):
 * ApprovalWriteService launch 建链置针后同事务发布 (重提走 launch 同样发布);
 * 刀3 起报销回写 handler 订阅 (提交建 reim 镜像行) —— 监听失败整体回滚。
 * reason/amount 为单据事由与金额列现值 (刀3 载荷扩: 消费方建行免再折 ext, amount 已是
 * lines 合计权威覆盖后的列值)。
 */
public record ApprovalSubmittedInput(
        Long formId,
        Integer formType,
        Long applicantUserId,
        String ext,
        String reason,
        BigDecimal amount) {
}
