package com.jc.oa.ocr;

import com.jc.oa.common.web.BizException;
import com.jc.oa.ocr.parser.OcrDocParser;
import com.jc.oa.ocr.parser.OcrParserCatalog;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 单据识别注册表: 分发按 type; 未知类型折 OCR-0002 (type 回显);
 * 「加单据只加类」的形状证明 —— 两个假实现仅凭构造注入 List 即同时入册, 注册表/控制器零改动。
 */
class OcrParserCatalogTest {

    /** 假单据 A (只给 type, 其余空实现 —— 注册表只消费 type) */
    static class FakeAlphaParser implements OcrDocParser {
        @Override
        public String type() {
            return "alpha-doc";
        }

        @Override
        public List<String> fieldKeys() {
            return List.of();
        }

        @Override
        public String guide() {
            return "";
        }
    }

    /** 假单据 B (同上) */
    static class FakeBetaParser implements OcrDocParser {
        @Override
        public String type() {
            return "beta-doc";
        }

        @Override
        public List<String> fieldKeys() {
            return List.of();
        }

        @Override
        public String guide() {
            return "";
        }
    }

    @Test
    @DisplayName("构造注入 List 即注册: 两个假实现同时入册, 按 type 精确分发")
    void registersAllParsersFromConstructorList() {
        OcrParserCatalog catalog = new OcrParserCatalog(List.of(new FakeAlphaParser(), new FakeBetaParser()));
        assertThat(catalog.require("alpha-doc").type()).isEqualTo("alpha-doc");
        assertThat(catalog.require("beta-doc").type()).isEqualTo("beta-doc");
    }

    @Test
    @DisplayName("未知类型折 OCR-0002, message 回显请求 type")
    void unknownTypeFoldsToOcr0002() {
        OcrParserCatalog catalog = new OcrParserCatalog(List.of(new FakeAlphaParser()));
        assertThatThrownBy(() -> catalog.require("no-such-doc"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo("OCR-0002"))
                .hasMessageContaining("no-such-doc");
    }
}
