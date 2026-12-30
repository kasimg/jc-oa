package com.jc.oa.supplier.parser;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 各单据类型的脏格式清洗: 金额抠数字 / 日期抠 ISO (区间取后段) / 「长期」落空 /
 * 信用代码与身份证号剥空白转大写 (末位 X 与 SupplierFormatGuard 同口径)。
 */
class OcrParserNormalizeTest {

    private final BusinessLicenseParser license = new BusinessLicenseParser();
    private final LegalIdFrontParser idFront = new LegalIdFrontParser();
    private final LegalIdBackParser idBack = new LegalIdBackParser();

    @Test
    @DisplayName("执照: 注册资本抠数字 (万元/千分位), 成立日期两种写法归 ISO")
    void licenseMoneyAndDate() {
        Map<String, String> out = license.normalize(Map.of(
                "capital", "注册资本 1,000.5万元人民币",
                "foundedAt", "2020年1月6日"));
        assertThat(out.get("capital")).isEqualTo("1000.5");
        assertThat(out.get("foundedAt")).isEqualTo("2020-01-06");
    }

    @Test
    @DisplayName("执照: 信用代码剥空白转大写; 日期抠不到落空串 (missing 路径)")
    void licenseUsciStripAndDateFallback() {
        Map<String, String> out = license.normalize(Map.of(
                "usci", " 91 1100 ma0x2k ",
                "licenseExp", "2099年13月99日"));
        assertThat(out.get("usci")).isEqualTo("911100MA0X2K");
        assertThat(out.get("licenseExp")).isEmpty();
    }

    @Test
    @DisplayName("执照有效期: 营业期限区间取后段; 「长期」落空串不硬造日期")
    void licenseExpRangeAndLongTerm() {
        Map<String, String> out = license.normalize(Map.of(
                "licenseExp", "营业期限 2015年03月10日至2035年3月10日",
                "foundedAt", "长期"));
        assertThat(out.get("licenseExp")).isEqualTo("2035-03-10");
        assertThat(out.get("foundedAt")).isEmpty();
    }

    @Test
    @DisplayName("身份证正面: 号码剥空白 + 末位 x 归大写; 姓名原样透传")
    void idFrontNoStrip() {
        Map<String, String> out = idFront.normalize(Map.of(
                "legalIdNo", "440300 19900101002x",
                "legal", "张三"));
        assertThat(out.get("legalIdNo")).isEqualTo("44030019900101002X");
        assertThat(out.get("legal")).isEqualTo("张三");
    }

    @Test
    @DisplayName("身份证背面: 有效期区间取后一个日期; 「长期」落空串")
    void idBackRangeAndLongTerm() {
        Map<String, String> out = idBack.normalize(Map.of(
                "legalIdExp", "2015.03.10-2035.03.10"));
        assertThat(out.get("legalIdExp")).isEqualTo("2035-03-10");
        Map<String, String> longTerm = idBack.normalize(Map.of("legalIdExp", "2015.03.10-长期"));
        assertThat(longTerm.get("legalIdExp")).isEmpty();
    }

    @Test
    @DisplayName("三种类型入册: 类型值域与前端常量逐字一致")
    void typeValuesPinned() {
        assertThat(license.type()).isEqualTo("business-license");
        assertThat(idFront.type()).isEqualTo("legal-id-front");
        assertThat(idBack.type()).isEqualTo("legal-id-back");
    }
}
