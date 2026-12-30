package com.jc.oa.supplier.service;

import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.mapping.SupplierMapping;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.hasText;

/**
 * 格式严校验器 (乙3), 挂 /supplier/change-submit 与 /supplier/save 两口。
 *
 * <p>只卡格式 / 范围 / 整数口径 —— 必填较真仍在 {@code validateCompany} (SUP-0004) 与
 * {@code validateContacts} (SUP-0006), 所以这里空值一律放行。口径与前端同一条：
 * 手机号归一去空白连字符 (前端 isMobilePhone 同式)、'%' 后缀先剥 (前端抽屉回显同款)；
 * 身份证含校验位算法 (GB 11643 加权因子/校验码)，15 位老证不支持 (计划风险节在案)。</p>
 *
 * <p>错误统一 SUP-0018 整包抛 —— 字段级细节由前端简提示分层承担，后端是绕过 UI 的兜底闸。</p>
 */
@Component
public class SupplierFormatGuard {

    /** 0~100 的占比上界 */
    private static final BigDecimal PCT_HUNDRED = BigDecimal.valueOf(100);

    /** 两个写入口共用的格式闸 (供应商 /supplier/change-submit 与商务 /supplier/save) */
    public void guard(SupplierProfileRequest p) {
        checkContacts(p.contacts());
        checkAccounts(p.accounts());
        if (SupplierConstants.TYPE_COMPANY.equals(p.type())) {
            checkPattern(p.usci(), SupplierConstants.RE_USCC);
        }
        // 证件号码按类型校验 (2026-10-30 并轨): 类型=身份证(企业档缺省同)走 GB 11643 校验位,
        // 护照/港澳通/台湾通/其他只按非空放行 —— 企业 legalIdNo 与个人 idNo 同规
        if (!hasText(p.idType()) || SupplierConstants.ID_TYPE_IDENTITY.equals(p.idType())) {
            checkIdCard(p.legalIdNo());
        }
        if (SupplierConstants.ID_TYPE_IDENTITY.equals(p.idType())) {
            checkIdCard(p.idNo());
        }
        checkNonNegInteger(p.capital());
        checkNonNegInteger(p.lastRevenue());
        if (p.people() != null && p.people() < 0) {
            throw SupplierErrorCode.FORMAT_BAD.of();
        }
        checkRevShare(p.revShare());
        checkTaxRate(p.taxRate());
    }

    private static void checkContacts(List<SupplierProfileRequest.Contact> contacts) {
        if (contacts == null) {
            return;
        }
        for (SupplierProfileRequest.Contact c : contacts) {
            checkPattern(normalizePhone(c.phone()), SupplierConstants.RE_PHONE);
            checkPattern(c.email(), SupplierConstants.RE_EMAIL);
        }
    }

    private static void checkAccounts(List<SupplierProfileRequest.Account> accounts) {
        if (accounts == null) {
            return;
        }
        for (SupplierProfileRequest.Account a : accounts) {
            checkDigits(a.acct(), SupplierConstants.ACCT_MIN_LEN, SupplierConstants.ACCT_MAX_LEN);
            checkDigits(a.bankNo(), SupplierConstants.BANK_NO_LEN, SupplierConstants.BANK_NO_LEN);
            if (hasText(a.remark()) && OaTexts.trim(a.remark()).length() > SupplierConstants.ACCOUNT_REMARK_MAX_LEN) {
                throw SupplierErrorCode.FORMAT_BAD.of();
            }
        }
    }

    /** 值非空时须整体匹配 (空值放行给必填层) */
    private static void checkPattern(String value, String regex) {
        if (hasText(value) && !value.matches(regex)) {
            throw SupplierErrorCode.FORMAT_BAD.of();
        }
    }

    /** 去空白后须为纯数字且位长在 [min, max]; 空放行 (账户 bank+acct 必填归 CONTACT_RULE) */
    private static void checkDigits(String value, int min, int max) {
        if (!hasText(value)) {
            return;
        }
        String digits = value.replaceAll(SupplierConstants.RE_ANY_SPACE, EMPTY);
        if (!digits.matches(SupplierConstants.RE_DIGITS) || digits.length() < min || digits.length() > max) {
            throw SupplierErrorCode.FORMAT_BAD.of();
        }
    }

    /** capital/lastRevenue (DTO 侧 Object 兼容数字串): 空放行; 非数字、负数、小数都拒 */
    private static void checkNonNegInteger(Object value) {
        if (!OaTexts.hasText(OaTexts.text(value))) {
            return;
        }
        BigDecimal num = SupplierMapping.num(value);
        if (num == null || num.signum() < 0 || num.stripTrailingZeros().scale() > 0) {
            throw SupplierErrorCode.FORMAT_BAD.of();
        }
    }

    /** revShare (读侧直出带 %): 空放行 (非必填, 空=0); 解析不出、越界、小数拒 */
    private static void checkRevShare(String value) {
        if (!hasText(value)) {
            return;
        }
        BigDecimal pct = SupplierMapping.parsePct(value);
        if (pct == null || pct.signum() < 0 || pct.compareTo(PCT_HUNDRED) > 0
                || pct.stripTrailingZeros().scale() > 0) {
            throw SupplierErrorCode.FORMAT_BAD.of();
        }
    }

    /** taxRate: 空放行; 解析不出或不在五值 (DB CHECK V9 同款) 拒 */
    private static void checkTaxRate(String value) {
        if (!hasText(value)) {
            return;
        }
        Integer vat = SupplierMapping.parseVat(value);
        if (vat == null || !SupplierConstants.VAT_RATES.contains(vat)) {
            throw SupplierErrorCode.FORMAT_BAD.of();
        }
    }

    private static void checkIdCard(String value) {
        if (hasText(value) && !isIdCard18(OaTexts.trim(value))) {
            throw SupplierErrorCode.FORMAT_BAD.of();
        }
    }

    /** 手机号归一 (前端 isMobilePhone 同式): 剥空白、全角空格与连字符 */
    private static String normalizePhone(String value) {
        return hasText(value) ? value.replaceAll(SupplierConstants.RE_PHONE_STRIP, EMPTY) : value;
    }

    /** 18 位身份证校验位算法 (GB 11643); 15 位老证不支持 (计划风险节在案) */
    public static boolean isIdCard18(String value) {
        if (value == null || value.length() != SupplierConstants.ID_NO_LEN) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < SupplierConstants.ID_NO_LEN - 1; i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
            sum += (c - '0') * SupplierConstants.ID_WEIGHTS[i];
        }
        return Character.toUpperCase(value.charAt(SupplierConstants.ID_NO_LEN - 1))
                == SupplierConstants.ID_CHECK_CODES[sum % SupplierConstants.ID_CHECK_MOD];
    }
}
