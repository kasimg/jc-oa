package com.jc.oa.ar.parser;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 销项发票识别清洗 (2026-12-22 收款管理发票 OCR 刀): 票种归一二选一 / 价税合计只收正数数字串 /
 * 税率归一五档 (多档/免税折空) / 购方名称去空白; 对不上与认不出一律折空串进 missing (前端手填)。
 */
class InvoiceOcrParserTest {

    private final InvoiceOcrParser parser = new InvoiceOcrParser();

    @Test
    @DisplayName("类型/字段键/提示词登记: sales-invoice 全票面字段齐备 (票号/日期/购销双方/票种/税率/三金额)")
    void typeAndKeysPinned() {
        assertThat(parser.type()).isEqualTo("sales-invoice");
        assertThat(parser.fieldKeys()).containsExactly("invoiceNo", "issuedOn", "buyerName", "buyerTaxId",
                "sellerName", "sellerTaxId", "type", "amountExcl", "taxAmount", "amount", "tax");
        assertThat(parser.guide()).contains("invoiceNo").contains("issuedOn").contains("sellerTaxId")
                .contains("amountExcl").contains("taxAmount").contains("amount").contains("tax");
    }

    @Test
    @DisplayName("票号/日期/双方税号清洗: 去标签与空白、日期转 ISO、税号大写并限长")
    void invoiceIdentityFieldsCleaned() {
        assertThat(norm("invoiceNo", " 2231 2000 0000 1234 5678 ")).isEqualTo("22312000000012345678");
        assertThat(norm("invoiceNo", "发票号码：12345678")).isEqualTo("12345678");
        assertThat(norm("invoiceNo", "发票号码: A12345678")).isEqualTo("A12345678");
        assertThat(norm("invoiceNo", "ab")).isEmpty();
        assertThat(norm("issuedOn", "2026年11月15日")).isEqualTo("2026-11-15");
        assertThat(norm("issuedOn", "2026.01.06")).isEqualTo("2026-01-06");
        assertThat(norm("issuedOn", "看不清")).isEmpty();
        assertThat(norm("buyerTaxId", " 9111 0000 ma00 0000 1a ")).isEqualTo("91110000MA0000001A");
        assertThat(norm("sellerTaxId", "纳税人识别号：91110000MA0000002B"))
                .isEqualTo("91110000MA0000002B");
        assertThat(norm("buyerTaxId", "123")).isEmpty();
        assertThat(norm("sellerName", " 开票主体有限公司 ")).isEqualTo("开票主体有限公司");
        assertThat(norm("amountExcl", "¥100.00元")).isEqualTo("100.00");
        assertThat(norm("taxAmount", "6.00")).isEqualTo("6.00");
        assertThat(norm("taxAmount", "-6.00")).isEmpty();
    }

    @Test
    @DisplayName("票种: 专票/普通发票及电子票归一二选一, 其他票种折空")
    void typeMapping() {
        assertThat(norm("type", "增值税专用发票")).isEqualTo("专票");
        assertThat(norm("type", "电子发票（增值税专用发票）")).isEqualTo("专票");
        assertThat(norm("type", "增值税普通发票")).isEqualTo("普票");
        assertThat(norm("type", "电子发票（普通发票）")).isEqualTo("普票");
        assertThat(norm("type", "机动车销售统一发票")).isEmpty();
        assertThat(norm("type", "")).isEmpty();
    }

    @Test
    @DisplayName("价税合计: 去币符/千分位/元后收正数数字串; 负数红冲与非法值折空")
    void amountMapping() {
        assertThat(norm("amount", "¥1,280.50元")).isEqualTo("1280.50");
        assertThat(norm("amount", "1280.50")).isEqualTo("1280.50");
        assertThat(norm("amount", "1,280")).isEqualTo("1280");
        assertThat(norm("amount", "-1280.00")).isEmpty();
        assertThat(norm("amount", "－1,280.00")).isEmpty();
        assertThat(norm("amount", "负 1280")).isEmpty();
        assertThat(norm("amount", "0.00")).isEmpty();
        assertThat(norm("amount", "abc")).isEmpty();
    }

    @Test
    @DisplayName("税率: 百分号/小数/裸数归一五档; 免税/0%/候选外/多档一律折空")
    void taxMapping() {
        assertThat(norm("tax", "6%")).isEqualTo("6%");
        assertThat(norm("tax", "税率 13 %")).isEqualTo("13%");
        assertThat(norm("tax", "0.09")).isEqualTo("9%");
        assertThat(norm("tax", "13")).isEqualTo("13%");
        assertThat(norm("tax", "1%")).isEqualTo("1%");
        assertThat(norm("tax", "3%")).isEqualTo("3%");
        assertThat(norm("tax", "免税")).isEmpty();
        assertThat(norm("tax", "不征税")).isEmpty();
        assertThat(norm("tax", "0%")).isEmpty();
        assertThat(norm("tax", "5%")).isEmpty();
        assertThat(norm("tax", "7%")).isEmpty();
        assertThat(norm("tax", "6% 13%")).isEmpty();
        assertThat(norm("tax", "6%\n13%")).isEmpty();
    }

    @Test
    @DisplayName("购方名称: 去首尾空白; 未声明键原样透传 (编排只保留声明键)")
    void buyerNameAndUnknownKey() {
        assertThat(norm("buyerName", " 北京快手科技有限公司 ")).isEqualTo("北京快手科技有限公司");
        Map<String, String> out = parser.normalize(Map.of("junk", "x"));
        assertThat(out).containsEntry("junk", "x");
    }

    private String norm(String key, String raw) {
        return parser.normalize(Map.of(key, raw)).get(key);
    }
}