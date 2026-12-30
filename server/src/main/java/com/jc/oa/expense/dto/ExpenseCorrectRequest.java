package com.jc.oa.expense.dto;

/**
 * POST /api/expense/correct 请求 (费用金额/要素更正, 关联原费用记录并留痕):
 * id = 费用单号; 空字段保持原值; reason = 更正原因 (必填)。
 */
public record ExpenseCorrectRequest(String id, String amount, String occurredOn,
        String category, String payee, String remark, String reason) {
}
