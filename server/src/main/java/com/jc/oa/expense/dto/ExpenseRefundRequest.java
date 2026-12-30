package com.jc.oa.expense.dto;

/**
 * POST /api/expense/refund 请求 (费用退款, 关联原费用记录):
 * id = 费用单号; amount = 退款金额 (>0 且不超过当前有效金额); refundDate = 退款日期 (可选);
 * reason = 退款原因 (必填)。有效金额 = 原金额 - 退款金额, 原值保留在留痕前后快照。
 */
public record ExpenseRefundRequest(String id, String amount, String refundDate, String reason) {
}
