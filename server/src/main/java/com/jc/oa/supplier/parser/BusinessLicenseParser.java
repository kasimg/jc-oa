package com.jc.oa.supplier.parser;

import com.jc.oa.common.base.OaConstants;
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
 * 营业执照识别定义: 名称 / 统一社会信用代码 / 法人 / 注册资本(万) / 成立日期 / 注册地址 / 执照有效期。
 * 经营范围、发照机关图上虽有但表单无对应字段, 提示词不声明 = 不提取 (表单形状不动)。
 * 实现 ocr 钦定 SPI {@link OcrDocParser}, Spring 装配即入 ocr 注册表 (2026-11-07 期3包H 随字段键归 supplier)。
 */
@Component
public class BusinessLicenseParser implements OcrDocParser {

    @Override
    public String type() {
        return SupplierOcrConstants.TYPE_LICENSE;
    }

    @Override
    public List<String> fieldKeys() {
        return List.of(SupplierConstants.NAME, SupplierConstants.USCI, SupplierConstants.LEGAL,
                SupplierConstants.CAPITAL, SupplierConstants.FOUNDED_AT, SupplierConstants.REG_ADDR,
                SupplierConstants.LICENSE_EXP);
    }

    @Override
    public String guide() {
        return SupplierOcrConstants.PROMPT_LICENSE;
    }

    /** 金额抠数字、日期抠 ISO、信用代码剥空白转大写; 「长期」执照期落空串进 missing */
    @Override
    public Map<String, String> normalize(Map<String, String> raw) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            out.put(entry.getKey(), clean(entry.getKey(), OaTexts.text(entry.getValue())));
        }
        return out;
    }

    private static String clean(String key, String value) {
        return switch (key) {
            case SupplierConstants.CAPITAL -> OcrDocParser.toNumber(value);
            case SupplierConstants.FOUNDED_AT, SupplierConstants.LICENSE_EXP -> {
                String iso = OcrDocParser.toDateIso(value);
                yield iso == null ? OaConstants.EMPTY : iso;
            }
            case SupplierConstants.USCI -> OcrDocParser.stripSpace(value).toUpperCase(Locale.ROOT);
            default -> value;
        };
    }
}
