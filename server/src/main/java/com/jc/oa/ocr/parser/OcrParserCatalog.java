package com.jc.oa.ocr.parser;

import com.jc.oa.ocr.OcrErrorCode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 单据识别注册表: 构造器注入收齐所有 {@link OcrDocParser} 实现成 type→parser 表 ——
 * 加单据 = 归属域新增实现类, 本类与端点零改动 (Spring 按接口装配即注册, 无手写登记; ocr 不 import 实现域)。
 * 未知类型折 OCR-0002 (type 回显), 防前端拼错静默走错定义。
 */
@Component
public class OcrParserCatalog {

    private final Map<String, OcrDocParser> byType;

    public OcrParserCatalog(List<OcrDocParser> parsers) {
        Map<String, OcrDocParser> out = new LinkedHashMap<>();
        for (OcrDocParser parser : parsers) {
            out.put(parser.type(), parser);
        }
        this.byType = Collections.unmodifiableMap(out);
    }

    /** 类型 → 定义; 未知类型折 OCR-0002 */
    public OcrDocParser require(String type) {
        OcrDocParser parser = byType.get(type);
        if (parser == null) {
            throw OcrErrorCode.TYPE_UNKNOWN.of(type);
        }
        return parser;
    }
}
