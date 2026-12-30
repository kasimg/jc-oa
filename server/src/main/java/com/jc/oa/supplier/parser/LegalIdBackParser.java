package com.jc.oa.supplier.parser;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.ocr.parser.OcrDocParser;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierOcrConstants;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 法人身份证国徽面识别定义: 有效期截止日 (区间取后段; 「长期」落空串进 missing, 不硬造日期)。
 * 背面没有姓名/证号, 那些在人像面 —— 两个入口各管各的, 不做跨面拼合。
 * 实现 ocr 钦定 SPI {@link OcrDocParser}, Spring 装配即入 ocr 注册表 (2026-11-07 期3包H 随字段键归 supplier)。
 */
@Component
public class LegalIdBackParser implements OcrDocParser {

    @Override
    public String type() {
        return SupplierOcrConstants.TYPE_ID_BACK;
    }

    @Override
    public List<String> fieldKeys() {
        return List.of(SupplierConstants.LEGAL_ID_EXP);
    }

    @Override
    public String guide() {
        return SupplierOcrConstants.PROMPT_ID_BACK;
    }

    /** 「2015.03.10-2035.03.10」→ 2035-03-10; 「长期」/ 抠不到 → 空串 (missing) */
    @Override
    public Map<String, String> normalize(Map<String, String> raw) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            String iso = OcrDocParser.toDateIso(OaTexts.text(entry.getValue()));
            out.put(entry.getKey(), iso == null ? OaConstants.EMPTY : iso);
        }
        return out;
    }
}
