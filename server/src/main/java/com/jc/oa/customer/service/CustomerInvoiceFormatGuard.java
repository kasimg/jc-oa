package com.jc.oa.customer.service;

import com.jc.oa.customer.CustomerConstants;
import com.jc.oa.customer.dto.CustomerInvoiceView;
import org.springframework.stereotype.Component;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaConstants.EMPTY;

/**
 * 客户开票行格式闸 (CUS-0012, 2026-10-27), 挂 /customer/save 一口, 在成组闸 (BR-CUS-3)
 * 同一 loop 内逐行判。空值一律放行 (必填归 CUS-0003), 且只复查改动过的行 ——
 * 后端是绕过 UI 的兜底闸 (SUP-0018 同款手法), 正则与前端 validators
 * (web/app 的 isUscc/isAcctNo/isInvoiceTel) 同一口径, 两边不同源就会出现「前端放行、后端笼统拒」。
 */
@Component
public class CustomerInvoiceFormatGuard {

    /** 三件全过返回 true: 税号 USCC / 银行账号 9-25 位数字 / 开票电话 5-20 位数字横线加号 */
    public boolean ok(CustomerInvoiceView row) {
        return checkPattern(row.taxNo(), CustomerConstants.RE_USCC)
                && checkDigits(row.acct(), CustomerConstants.ACCT_MIN_LEN, CustomerConstants.ACCT_MAX_LEN)
                && checkPattern(normalizeSpace(row.tel()), CustomerConstants.RE_INVOICE_TEL);
    }

    /** 值非空时须整体匹配 (空值放行给必填层) */
    private static boolean checkPattern(String value, String regex) {
        return !OaTexts.hasText(value) || value.matches(regex);
    }

    /** 去空白后须为纯数字且位长在 [min, max]; 空放行 */
    private static boolean checkDigits(String value, int min, int max) {
        if (!OaTexts.hasText(value)) {
            return true;
        }
        String digits = value.replaceAll(CustomerConstants.RE_ANY_SPACE, EMPTY);
        return digits.matches(CustomerConstants.RE_DIGITS) && digits.length() >= min && digits.length() <= max;
    }

    /** 开票电话归一: 剥空白 (横线/加号在允许集内不剥) */
    private static String normalizeSpace(String value) {
        return OaTexts.hasText(value) ? value.replaceAll(CustomerConstants.RE_ANY_SPACE, EMPTY) : value;
    }
}
