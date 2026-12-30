package com.jc.oa.expense.dto;

/**
 * POST /api/expense/pay 请求 (记录实际收付, 现金流按真实收付日):
 * id = 费用单号; paidOn = 实际收付日期 yyyy-MM-dd; paidAmount = 实际收付金额
 * (空 = 当前有效金额); reason = 说明 (可选)。
 */
public record ExpensePayRequest(String id, String paidOn, String paidAmount, String reason) {
}
