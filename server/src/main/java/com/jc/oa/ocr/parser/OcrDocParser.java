package com.jc.oa.ocr.parser;

import com.jc.oa.ocr.OcrConstants;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.jc.oa.common.base.OaConstants.EMPTY;

/**
 * 单据识别定义 (策略接口, 钦定 SPI): 一种单据 = 一个实现类, Spring 收齐进 {@link OcrParserCatalog} ——
 * 加单据类型只加类, 注册表 / 端点 / 通用组件零改动 (开闭)。实现类住认得字段键的归属域
 * (供应商材料三件 = supplier.parser, 2026-11-07 期3包H 迁出), ocr 只定义接口与登记方式, 不依赖实现域。
 * 字段键 = 各域表单字段名 (前端零映射回填); 输出契约 = 模型回单层 JSON, 键 = {@link #fieldKeys()}。
 */
public interface OcrDocParser {

    /** 单据类型标识 (归属域常量自持, 前端请求 type 同值) */
    String type();

    /** 声明的目标字段键 (识别结果只保留这些键, 缺口进 missing 提示手填) */
    List<String> fieldKeys();

    /** 识图提示词 (发给 GLM 的 text 段, 文本单源在归属域常量) */
    String guide();

    /** 脏格式清洗 (万元/长期/日期段/全角; 默认原样透传, 实现类按需覆盖) */
    default Map<String, String> normalize(Map<String, String> raw) {
        return raw;
    }

    /** 日期抠取正则 (单次预编译; 类内共享) */
    Pattern DATE_PARTS = Pattern.compile(OcrConstants.RE_DATE_PARTS);

    /**
     * 抠 ISO 日期: 「2020年1月6日 / 2020.01.06 / 2020-01-06」→ 2020-01-06;
     * 一段文本里多个日期取**最后一个** (营业期限/证件有效期都是区间, 截止日在后);
     * 月/日过界 (「13月99日」) 不取 —— OCR 脏串宁缺勿滥, 缺了进 missing 手填;
     * 含「长期」= 无截止日 → null (调用侧落空串进 missing)。
     */
    static String toDateIso(String raw) {
        if (raw == null || raw.contains(OcrConstants.TEXT_LONG_TERM)) {
            return null;
        }
        Matcher m = DATE_PARTS.matcher(raw);
        String last = null;
        while (m.find()) {
            int month = Integer.parseInt(m.group(2));
            int day = Integer.parseInt(m.group(3));
            if (month >= 1 && month <= 12 && day >= 1 && day <= 31) {
                last = String.format(OcrConstants.FMT_ISO_DATE,
                        Integer.parseInt(m.group(1)), month, day);
            }
        }
        return last;
    }

    /** 抠数字段: 「1000万元 / 1,000.50」→ 1000 / 1000.50; 抠不到 = 空串 */
    static String toNumber(String raw) {
        if (raw == null) {
            return EMPTY;
        }
        return raw.replaceAll(OcrConstants.RE_NON_NUMERIC, EMPTY);
    }

    /** 剥空白 (身份证号「660102 1990…」族); 全角空格在 \s 外, 单列 RE_SPACE 时不处理 */
    static String stripSpace(String raw) {
        if (raw == null) {
            return EMPTY;
        }
        return raw.replaceAll(OcrConstants.RE_SPACE, EMPTY);
    }
}
