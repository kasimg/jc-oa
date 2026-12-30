package com.jc.oa;

import com.jc.oa.common.web.BizException;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.service.SupplierFormatGuard;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 乙3 单测: 格式严校验器纯函数面 —— 合法/非法各几例, 不起 Spring。
 * 挂两口 (change-submit / save) 的整链行为由既有供应商写链集成测试覆盖。
 */
class SupplierFormatGuardTest {

    private final SupplierFormatGuard guard = new SupplierFormatGuard();

    /** 除给定两段外全 null = 空值全放行 (必填归 SUP-0004/0006, 不归这层) */
    private static SupplierProfileRequest req(List<SupplierProfileRequest.Contact> contacts,
            List<SupplierProfileRequest.Account> accounts, String type, Object capital,
            String revShare, Integer people, String taxRate, String usci,
            String legalIdNo, String idType, String idNo) {
        return new SupplierProfileRequest("S-0001", null, type, null, null, null, null, null,
                capital, null, null, null, revShare, people, usci, null, null, taxRate, null,
                null, null, null, legalIdNo, null, idType, idNo, null, null,
                contacts, accounts, null, null, null, null, null, null, null, null, null);
    }

    private SupplierProfileRequest.Contact contact(String phone, String email) {
        return new SupplierProfileRequest.Contact("甲", "", phone, email, "", "主对接人", true);
    }

    private SupplierProfileRequest.Account account(String bankNo, String acct) {
        return new SupplierProfileRequest.Account(null, "招商银行", bankNo, acct, "某某", true, null);
    }

    private void assertBad(SupplierProfileRequest req) {
        assertThatThrownBy(() -> guard.guard(req))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code())
                        .isEqualTo(SupplierErrorCode.FORMAT_BAD.code()));
    }

    @Test
    void allBlankPasses() {
        assertThatCode(() -> guard.guard(req(null, null, null, null, null, null, null, null, null, null, null)))
                .doesNotThrowAnyException();
    }

    @Test
    void phoneAcceptsBareSpacedAndPrefixedRejectsLandline() {
        assertThatCode(() -> guard.guard(req(List.of(
                contact("139 0000 0001", ""), contact("+8613900000002", "")), null,
                null, null, null, null, null, null, null, null, null))).doesNotThrowAnyException();
        assertBad(req(List.of(contact("0755-88886666", "")), null,
                null, null, null, null, null, null, null, null, null));
        assertBad(req(List.of(contact("12345678901", "")), null,
                null, null, null, null, null, null, null, null, null));
    }

    @Test
    void emailCheckedOnlyWhenFilled() {
        assertThatCode(() -> guard.guard(req(List.of(contact("13900000001", "a@b.co")), null,
                null, null, null, null, null, null, null, null, null))).doesNotThrowAnyException();
        assertBad(req(List.of(contact("13900000001", "a@b")), null,
                null, null, null, null, null, null, null, null, null));
    }

    @Test
    void acctAndBankNoDigitsAndLength() {
        assertThatCode(() -> guard.guard(req(null, List.of(account("308584000013", "755 9000 000")),
                null, null, null, null, null, null, null, null, null))).doesNotThrowAnyException();
        assertBad(req(null, List.of(account("308584000013", "75590000")),
                null, null, null, null, null, null, null, null, null));
        assertBad(req(null, List.of(account("3085840000", "7559000000")),
                null, null, null, null, null, null, null, null, null));
        assertBad(req(null, List.of(account("308584000013", "7559000ab0")),
                null, null, null, null, null, null, null, null, null));
    }

    @Test
    void usccCheckedOnlyForCorp() {
        assertThatCode(() -> guard.guard(req(null, null, "企业", null, null, null, null,
                "91350211MA0000000A", null, null, null))).doesNotThrowAnyException();
        // 个人档不卡 usci; 企业档 usci 含字符集外字母 (I/O/S/V/Z) 拒
        assertThatCode(() -> guard.guard(req(null, null, "个人", null, null, null, null,
                "OOPS", null, null, null))).doesNotThrowAnyException();
        assertBad(req(null, null, "企业", null, null, null, null,
                "91350211MA0000000O", null, null, null));
    }

    @Test
    void idCardChecksumEnforced() {
        // 合法样例: 前 17 位 11010119900307000 按加权因子算出校验位 3; X 结尾合法号 = sum%11==2
        assertThat(SupplierFormatGuard.isIdCard18("110101199003070003")).isTrue();
        assertThat(SupplierFormatGuard.isIdCard18("11010119900307002X")).isTrue();
        assertThat(SupplierFormatGuard.isIdCard18("11010119900307002x")).isTrue();
        // 校验位差一 / 15 位老证 / 中途混字母 → 拒 (15 位不支持, 计划风险节在案)
        assertThat(SupplierFormatGuard.isIdCard18("110101199003070004")).isFalse();
        assertThat(SupplierFormatGuard.isIdCard18("11010119900307")).isFalse();
        assertThat(SupplierFormatGuard.isIdCard18("11010119900307X003")).isFalse();
        assertBad(req(null, null, null, null, null, null, null, null,
                "110101199003070004", null, null));
        // idNo 只在证件类型=身份证时卡
        assertBad(req(null, null, null, null, null, null, null, null,
                null, "身份证", "110101199003070004"));
        assertThatCode(() -> guard.guard(req(null, null, null, null, null, null, null, null,
                null, "护照", "PAS-PH-012345"))).doesNotThrowAnyException();
        // 2026-10-30 并轨: legalIdNo 同规按类型 —— 类型缺省/身份证仍卡校验位, 护照等非身份证只按非空放行
        assertThatCode(() -> guard.guard(req(null, null, null, null, null, null, null, null,
                "110101199003070003", "护照", null))).doesNotThrowAnyException();
        assertThatCode(() -> guard.guard(req(null, null, null, null, null, null, null, null,
                "110101199003070003", "其他", null))).doesNotThrowAnyException();
        assertBad(req(null, null, null, null, null, null, null, null,
                "110101199003070004", "身份证", null));
        assertThatCode(() -> guard.guard(req(null, null, null, null, null, null, null, null,
                "110101199003070003", null, null))).doesNotThrowAnyException();
    }

    @Test
    void integerFieldsRejectDecimalNegativeAndGarbage() {
        assertThatCode(() -> guard.guard(req(null, null, null, 100, null, 0, null, null, null, null, null)))
                .doesNotThrowAnyException();
        assertThatCode(() -> guard.guard(req(null, null, null, "555", null, null, null, null, null, null, null)))
                .doesNotThrowAnyException();
        assertBad(req(null, null, null, "100.5", null, null, null, null, null, null, null));
        assertBad(req(null, null, null, -5, null, null, null, null, null, null, null));
        assertBad(req(null, null, null, "abc", null, null, null, null, null, null, null));
        assertBad(req(null, null, null, null, null, -1, null, null, null, null, null));
    }

    @Test
    void revShareAndTaxRateValueDomains() {
        assertThatCode(() -> guard.guard(req(null, null, null, null, "35%", null, "6%", null, null, null, null)))
                .doesNotThrowAnyException();
        assertThatCode(() -> guard.guard(req(null, null, null, null, "35", null, "6", null, null, null, null)))
                .doesNotThrowAnyException();
        assertBad(req(null, null, null, null, "120", null, null, null, null, null, null));
        assertBad(req(null, null, null, null, "3.5", null, null, null, null, null, null));
        assertBad(req(null, null, null, null, null, null, "7%", null, null, null, null));
        assertBad(req(null, null, null, null, null, null, "abc", null, null, null, null));
    }
}
