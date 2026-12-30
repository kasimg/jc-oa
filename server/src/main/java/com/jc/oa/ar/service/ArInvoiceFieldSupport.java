package com.jc.oa.ar.service;

import com.jc.oa.ar.dto.ArInvoiceFormInput;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.ArOcrConstants;
import com.jc.oa.ar.dto.ArInvoiceAttachmentRequest;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;

/**
 * 销项发票字段解析辅助 (ticket 04): 票面三金额核对/推导、原件路径校验、OCR 原值声明键过滤
 * 与人工确认值快照构造 (从 ArInvoiceValidator 拆出控类长)。
 */
final class ArInvoiceFieldSupport {

    private ArInvoiceFieldSupport() {
    }

    /** 票面三金额 (价税合计/不含税/税额, 均已取整到分) */
    record Amounts(BigDecimal gross, BigDecimal excl, BigDecimal tax) {
    }

    /** 票面三金额: 价税合计必填正数; 不含税+税额可推导或提交, 提交时必须相加等于价税合计 */
    static Amounts resolveAmounts(BigDecimal grossRaw, BigDecimal exclRaw, BigDecimal taxRaw,
            BigDecimal rate, FinInvoiceEntity existing, boolean touched) {
        BigDecimal gross = requireGross(grossRaw);
        if (exclRaw == null && taxRaw == null) {
            return derivedOrExisting(gross, rate, existing, touched);
        }
        return explicitAmounts(gross, exclRaw, taxRaw);
    }

    private static BigDecimal requireGross(BigDecimal raw) {
        if (raw == null || raw.signum() <= 0) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return OaMoneyUtils.cents(raw);
    }

    private static Amounts derivedOrExisting(BigDecimal gross, BigDecimal rate,
            FinInvoiceEntity existing, boolean touched) {
        if (existing != null && !touched) {
            BigDecimal excl = existing.getAmountExcl() != null ? OaMoneyUtils.cents(existing.getAmountExcl())
                    : ArMapping.derivedExcl(gross, rate);
            BigDecimal tax = existing.getTaxAmount() != null ? OaMoneyUtils.cents(existing.getTaxAmount())
                    : ArMapping.derivedTax(gross, excl);
            return new Amounts(gross, excl, tax);
        }
        BigDecimal excl = ArMapping.derivedExcl(gross, rate);
        return new Amounts(gross, excl, ArMapping.derivedTax(gross, excl));
    }

    private static Amounts explicitAmounts(BigDecimal gross, BigDecimal exclRaw, BigDecimal taxRaw) {
        BigDecimal excl = exclRaw != null ? OaMoneyUtils.cents(exclRaw)
                : OaMoneyUtils.cents(gross.subtract(OaMoneyUtils.cents(taxRaw)));
        BigDecimal tax = taxRaw != null ? OaMoneyUtils.cents(taxRaw)
                : OaMoneyUtils.cents(gross.subtract(OaMoneyUtils.cents(exclRaw)));
        if (excl.signum() < 0 || tax.signum() < 0 || excl.add(tax).compareTo(gross) != 0) {
            throw ArErrorCode.AMOUNT_MISMATCH.of();
        }
        return new Amounts(gross, excl, tax);
    }

    /** 发票原件附件: path 必须为 ar 域落盘路径; 全空视为未上传 */
    static ArInvoiceFormInput.Attachment attachment(ArInvoiceAttachmentRequest req) {
        if (req == null) {
            return null;
        }
        String path = trim(req.path());
        String name = trim(req.name());
        if (path.isEmpty() && name.isEmpty() && req.size() == null) {
            return null;
        }
        if (!path.startsWith("ar/") || path.contains("..")) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        String display = OaTexts.firstNonBlank(name, path.substring(path.lastIndexOf('/') + 1));
        return new ArInvoiceFormInput.Attachment(display, req.size() == null ? 0L : Math.max(0L, req.size()),
                trim(req.type()), path);
    }

    /** OCR 原值只留声明字段键 (防模型多吐/前端夹带); 空值不入 */
    static Map<String, Object> ocrRaw(Map<String, Object> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            if (entry.getValue() == null || !ArOcrConstants.FIELD_KEYS.contains(entry.getKey())) {
                continue;
            }
            String value = trim(String.valueOf(entry.getValue()));
            if (!value.isEmpty()) {
                out.put(entry.getKey(), value);
            }
        }
        return out;
    }

    /** 人工确认值 (与 OCR 字段同键名, 供提交前差异对照) */
    static Map<String, Object> confirmed(ArInvoiceFormInput.Fields f) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(ArOcrConstants.KEY_INVOICE_NO, f.invoiceNo());
        out.put(ArOcrConstants.KEY_ISSUED_ON, ArMapping.date(f.issuedOn()));
        out.put(ArOcrConstants.KEY_BUYER_NAME, f.buyerName());
        out.put(ArOcrConstants.KEY_BUYER_TAX_ID, f.buyerTaxId());
        out.put(ArOcrConstants.KEY_SELLER_NAME, f.sellerName());
        out.put(ArOcrConstants.KEY_SELLER_TAX_ID, f.sellerTaxId());
        out.put(ArOcrConstants.KEY_TYPE, f.type());
        out.put(ArOcrConstants.KEY_TAX, ArMapping.taxText(f.taxRate()));
        out.put(ArOcrConstants.KEY_AMOUNT_EXCL, OaMoneyUtils.moneyText(f.amountExcl()));
        out.put(ArOcrConstants.KEY_TAX_AMOUNT, OaMoneyUtils.moneyText(f.taxAmount()));
        out.put(ArOcrConstants.KEY_AMOUNT, OaMoneyUtils.moneyText(f.amountIncl()));
        out.put("deduct", ArMapping.deductText(f.deduct()));
        out.put("customer", text(f.target().customerId()));
        out.put("proj", f.target().projCode());
        return out;
    }
}
