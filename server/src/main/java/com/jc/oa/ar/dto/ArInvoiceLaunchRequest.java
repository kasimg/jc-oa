package com.jc.oa.ar.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 开票并生成待收款请求 (reconcile ticket 04): 按真实票号/票面开票日/开票主体/价税合计登记。
 * 金额三者 (amount 价税合计 / amountExcl 不含税 / taxAmount 税额) 可全部提交或只给合计推导;
 * ocrRaw = OCR 识别原值 (只用于留痕与提交前差异, 可空), attachment = 发票原件。
 */
public record ArInvoiceLaunchRequest(String customer, String proj, String invoiceNo, String issuedOn,
        String type, String tax, String deduct, BigDecimal amount, BigDecimal amountExcl,
        BigDecimal taxAmount, String buyerName, String buyerTaxId, String sellerName,
        String sellerTaxId, List<String> settleIds, ArInvoiceAttachmentRequest attachment,
        Map<String, Object> ocrRaw, String dueOn) {
}
