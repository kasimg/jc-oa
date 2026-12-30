package com.jc.oa.expense.dto;

/** 费用关联凭证行 (存储的发票/报销单/补充凭证 + 由 bank_flow_match 现算的流水核销) */
public record ExpenseVoucherView(Long id, String type, String typeText, String ref,
        String amount, String note) {
}
