package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;

/**
 * 登记基地支出收付流水请求（正数付款、负数退款/冲减，按流水号防重）。
 */
public record BaseExpensePaymentAddRequest(
        @NotNull(message = "请指定基地支出单") Long expenseId,
        @NotBlank(message = "请填写实际发生日") String paidOn,
        @NotNull(message = "请填写收付金额") BigDecimal amount,
        @NotBlank(message = "请填写付款账户") String payAccount,
        @NotBlank(message = "请填写流水号") String serialNo,
        String remark,
        List<BaseExpenseAttachmentInput> attachments) {
}
