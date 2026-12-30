package com.jc.oa.ar;

import java.util.List;

/**
 * 销项发票识别定义常量: 单据类型值域 + 识别字段键 + 识图提示词。
 * 字段键 = 识别结果 fields 键 (前端按此回填/校正/记录 OCR 原值); 识别基建 (GLM 通道 / 解析框架 / 编排)
 * 留 ocr 域, 业务词随归属于 ar 域。加单据类型 = ar/parser 加 {@code *Parser} 实现类 + 此处登记类型与提示词。
 */
public final class ArOcrConstants {

    /** 单据类型: 销项发票图片识别 (前端请求 type 同值, web/src/biz/attach.ts OcrDocType) */
    public static final String TYPE_SALES_INVOICE = "sales-invoice";

    /** 识别字段键: 发票号码 (真实票号, 登记后不再自动生成) */
    public static final String KEY_INVOICE_NO = "invoiceNo";
    /** 识别字段键: 开票日期 (票面开票日 yyyy-MM-dd, 归入开票月) */
    public static final String KEY_ISSUED_ON = "issuedOn";
    /** 识别字段键: 购方名称 (发票上的购方全称, 同时用于匹配客户/抬头) */
    public static final String KEY_BUYER_NAME = "buyerName";
    /** 识别字段键: 购方税号 */
    public static final String KEY_BUYER_TAX_ID = "buyerTaxId";
    /** 识别字段键: 销方名称 (我方开票主体, 独立于供应商打款主体) */
    public static final String KEY_SELLER_NAME = "sellerName";
    /** 识别字段键: 销方税号 */
    public static final String KEY_SELLER_TAX_ID = "sellerTaxId";
    /** 识别字段键: 发票类型 (专票/普票, 对应开票表单 type) */
    public static final String KEY_TYPE = "type";
    /** 识别字段键: 不含税金额 */
    public static final String KEY_AMOUNT_EXCL = "amountExcl";
    /** 识别字段键: 税额 */
    public static final String KEY_TAX_AMOUNT = "taxAmount";
    /** 识别字段键: 价税合计 (含税, 正数数字串, 对应开票表单 amount) */
    public static final String KEY_AMOUNT = "amount";
    /** 识别字段键: 税率 (五档之一, 对应开票表单 tax) */
    public static final String KEY_TAX = "tax";

    /** 全部声明字段键 (顺序 = parser 输出顺序; 也用于 OCR 原值只留声明键) */
    public static final List<String> FIELD_KEYS = List.of(KEY_INVOICE_NO, KEY_ISSUED_ON,
            KEY_BUYER_NAME, KEY_BUYER_TAX_ID, KEY_SELLER_NAME, KEY_SELLER_TAX_ID, KEY_TYPE,
            KEY_AMOUNT_EXCL, KEY_TAX_AMOUNT, KEY_AMOUNT, KEY_TAX);

    /** 识图提示词 (输出契约 = 单层 JSON, 键 = InvoiceOcrParser 声明的字段键) */
    public static final String PROMPT_SALES_INVOICE =
            "识别这张增值税发票图片，只输出一个 JSON 对象，不要 markdown 代码块、不要任何解释文字。"
            + "键固定为：invoiceNo=发票号码（去掉空格和「发票号码」标签），"
            + "issuedOn=开票日期（转成 YYYY-MM-DD），"
            + "buyerName=购买方名称（发票上的购方全称），"
            + "buyerTaxId=购买方纳税人识别号（税号，只输出字母数字），"
            + "sellerName=销售方名称（发票上的销方全称），"
            + "sellerTaxId=销售方纳税人识别号（税号，只输出字母数字），"
            + "type=发票类型（增值税专用发票输出「专票」，增值税普通发票或电子普通发票输出「普票」，其他票种输出空串），"
            + "amountExcl=不含税金额（只输出数字，去掉 ¥ 和千分位逗号），"
            + "taxAmount=税额（只输出数字，去掉 ¥ 和千分位逗号），"
            + "amount=价税合计（含税的小写金额，只输出数字，去掉 ¥ 和千分位逗号；红冲或负数输出空串），"
            + "tax=税率（单一税率输出如「6%」，一票多档税率或免税、不征税输出空串）。"
            + "看不清或图上没有的键输出空串，不要增删键。";

    private ArOcrConstants() {
    }
}
