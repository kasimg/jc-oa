package com.jc.oa.supplier;

/**
 * 供应商材料识别定义常量 (2026-11-07 域边界从严刀期3包H 自 ocr 迁入, 值逐字不变): 单据类型值域 + 识图提示词。
 * 字段键 = 供应商表单字段名 ({@link SupplierConstants}), 前端零映射回填; 识别基建 (GLM 通道 / 解析框架 /
 * 编排) 留 ocr 域, 不认业务词。加单据类型 = supplier/parser 加 {@code *Parser} 实现类 + 此处登记类型与提示词,
 * 注册表与端点零改动。
 */
public final class SupplierOcrConstants {

    // ---- 单据类型值域 (前端请求 type 同值, web/src/api/ocr.ts OcrDocType) ----
    public static final String TYPE_LICENSE = "business-license";
    public static final String TYPE_ID_FRONT = "legal-id-front";
    public static final String TYPE_ID_BACK = "legal-id-back";

    // ---- 识图提示词 (输出契约 = 单层 JSON, 键 = 各 Parser 声明的表单字段名) ----
    public static final String PROMPT_LICENSE =
            "识别这张营业执照照片，只输出一个 JSON 对象，不要 markdown 代码块、不要任何解释文字。"
            + "键固定为：name=供应商名称（执照上的名称），usci=统一社会信用代码（18位），"
            + "legal=法定代表人姓名，capital=注册资本（只输出数字，单位万元，如 1000），"
            + "foundedAt=成立日期（YYYY-MM-DD），regAddr=住所/注册地址，"
            + "licenseExp=营业期限的截止日期（YYYY-MM-DD，取期限的后一段；若为「长期」输出空串）。"
            + "看不清或图上没有的键输出空串，不要增删键。";
    public static final String PROMPT_ID_FRONT =
            "识别这张身份证人像面照片，只输出一个 JSON 对象，不要 markdown 代码块、不要任何解释文字。"
            + "键固定为：legal=姓名，legalIdNo=公民身份号码（18 位，末位 X 用大写）。"
            + "看不清或图上没有的键输出空串，不要增删键。";
    public static final String PROMPT_ID_BACK =
            "识别这张身份证国徽面照片，只输出一个 JSON 对象，不要 markdown 代码块、不要任何解释文字。"
            + "键固定为：legalIdExp=身份证有效期的截止日期（YYYY-MM-DD，格式如「2015.03.10-2035.03.10」取后一个日期；"
            + "若为「长期」输出空串）。看不清或图上没有的键输出空串，不要增删键。";

    private SupplierOcrConstants() {
    }
}
