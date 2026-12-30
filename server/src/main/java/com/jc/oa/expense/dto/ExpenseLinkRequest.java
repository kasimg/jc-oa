package com.jc.oa.expense.dto;

/**
 * POST /api/expense/link 请求 (同一笔费用关联补充凭证):
 * id = 费用单号; voucherType = invoice 发票 / reim 项目报销单 / other 其他补充凭证;
 * voucherRef = 凭证引用 (发票号 / 报销单号 / 补充凭证说明); amount/note 可选。
 * 银行流水核销走 POST /api/bank/writeoff (docId = 费用单号)。
 */
public record ExpenseLinkRequest(String id, String voucherType, String voucherRef,
        String amount, String note) {
}
