package com.jc.oa.baseoperating.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 基地支出收付流水视图（append-only：正数付款、负数退款或冲减）。
 */
public record BaseExpensePaymentView(
        Long id,
        Long expenseId,
        Long baseId,
        String paidOn,
        BigDecimal amount,
        String payAccount,
        List<BaseExpenseAttachmentInput> attachments,
        String remark,
        String serialNo,
        String createdByName,
        String createdAt) {
}
