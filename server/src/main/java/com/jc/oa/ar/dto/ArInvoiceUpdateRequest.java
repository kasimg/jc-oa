package com.jc.oa.ar.dto;

import java.math.BigDecimal;

/**
 * 保存后更正发票请求: 未提交 (null) 的字段沿用原值; 关键字段变化必须填 reason。
 */
public record ArInvoiceUpdateRequest(String id, String customer, String proj, String invoiceNo,
        String issuedOn, String type, String tax, String deduct, BigDecimal amount,
        BigDecimal amountExcl, BigDecimal taxAmount, String buyerName, String buyerTaxId,
        String sellerName, String sellerTaxId, String reason) {
}
