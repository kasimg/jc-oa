package com.jc.oa.customer.dto;

/**
 * 开票信息行 (bootstrap customers[].invoices 元素 = 写端点 invoices[] 元素, 同一形状)。
 * 键名逐个对齐抓包 (title/taxNo/tel/bank/acct/addr/mail), 与前端 CustInvoice 接口逐字段同名。
 * 值一律 string, null 读映射时归一为 "" (抓包恒字符串, 前端 includes/trim 不吃 null)。
 * Map 形状 = {@code CustomerMapping.toMap(CustomerInvoiceView)} (键序 = 抓包键序)。
 */
public record CustomerInvoiceView(
        String title,
        String taxNo,
        String tel,
        String bank,
        String acct,
        String addr,
        String mail) {
}
