package com.jc.oa.supplier.parser;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.ocr.parser.OcrDocParser;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierOcrConstants;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 法人身份证人像面识别定义: 姓名 + 18 位公民身份号码 (末位 X 归大写, 与 SupplierFormatGuard 校验同口径)。
 * 实现 ocr 钦定 SPI {@link OcrDocParser}, Spring 装配即入 ocr 注册表 (2026-11-07 期3包H 随字段键归 supplier)。
 */
@Component
public class LegalIdFrontParser implements OcrDocParser {

    @Override
    public String type() {
        return SupplierOcrConstants.TYPE_ID_FRONT;
    }

    @Override
    public List<String> fieldKeys() {
        return List.of(SupplierConstants.LEGAL, SupplierConstants.LEGAL_ID_NO);
    }

    @Override
    public String guide() {
        return SupplierOcrConstants.PROMPT_ID_FRONT;
    }

    @Override
    public Map<String, String> normalize(Map<String, String> raw) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            String value = OaTexts.text(entry.getValue());
            out.put(entry.getKey(), SupplierConstants.LEGAL_ID_NO.equals(entry.getKey())
                    ? OcrDocParser.stripSpace(value).toUpperCase(Locale.ROOT)
                    : value);
        }
        return out;
    }
}
