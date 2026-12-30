package com.jc.oa.inquiry;

/**
 * 询报价记录域常量 (ticket 03, ADR 0008 历史计价台账前置): 读键/写点/状态码/列宽/JSONB 键单源.
 * 询报价可在立项前独立存在; 成交后按项目编号关联目标项目, 未成交保留与可选原因.
 */
public final class InquiryConstants {

    /** 读键: 询报价记录列表/项目追溯 (GET /api/inquiries) */
    public static final String READ_KEY = "inquiries";
    /** 写点: 新建/编辑/标记未成交/关联项目 */
    public static final String EDIT_POINT = "inquiry.edit";

    /** 表名 (实体 @TableName 同源) */
    public static final String TABLE = "inquiry_quote";

    /** 状态码: 0 跟进中 / 1 已成交(已关联项目) / 2 未成交 */
    public static final String STATUS_OPEN = "0";
    public static final String STATUS_WON = "1";
    public static final String STATUS_LOST = "2";

    /** 默认来源词 (ADR 0008 保留来源; 可由表单补充) */
    public static final String DEFAULT_SOURCE = "询报价记录";

    /** 附件个数上限 (与 FileStore biz=inquiry 同域) */
    public static final int ATTACH_MAX = 5;
    /** 文本列宽上限 (与 V383 列宽一致) */
    public static final int CUSTOMER_NAME_MAX = 200;
    public static final int STAGE_MAX = 100;
    public static final int DATA_TYPE_MAX = 100;
    public static final int UNIT_MAX = 50;
    public static final int QUEUE_MAX = 100;
    public static final int RAW_NOTE_MAX = 2000;
    public static final int LOST_REASON_MAX = 500;
    public static final int SOURCE_MAX = 64;
    public static final int REASON_MAX = 500;
    /** 结构化计价条件条数与单项长度上限 */
    public static final int CONDITION_MAX = 20;
    public static final int CONDITION_NAME_MAX = 50;
    public static final int CONDITION_VALUE_MAX = 200;
    /** 单价最大业务精度 (NUMERIC(20,8)) */
    public static final int PRICE_SCALE_MAX = 8;

    /** 对外单据码前缀 (读侧展示与留痕 docCode 同形: INQ-<id>) */
    public static final String CODE_PREFIX = "INQ-";
    public static final String FMT_CODE = CODE_PREFIX + "%d";

    /** JSONB 条件项键 */
    public static final String KEY_NAME = "name";
    public static final String KEY_VALUE = "value";

    /** 留痕字段键与展示词 */
    public static final String FIELD_CUSTOMER = "customer";
    public static final String LABEL_CUSTOMER = "客户";
    public static final String FIELD_BIZ_DATE = "bizDate";
    public static final String LABEL_BIZ_DATE = "业务时间";
    public static final String FIELD_STAGE = "stage";
    public static final String LABEL_STAGE = "环节";
    public static final String FIELD_DATA_TYPE = "dataType";
    public static final String LABEL_DATA_TYPE = "数据类型";
    public static final String FIELD_UNIT = "unit";
    public static final String LABEL_UNIT = "计价单位";
    public static final String FIELD_QUEUE = "queue";
    public static final String LABEL_QUEUE = "队列";
    public static final String FIELD_QUOTE_PRICE = "quotePrice";
    public static final String LABEL_QUOTE_PRICE = "报价单价";
    public static final String FIELD_QUOTE_AMOUNT = "quoteAmount";
    public static final String LABEL_QUOTE_AMOUNT = "报价金额";
    public static final String FIELD_CONDITIONS = "conditions";
    public static final String LABEL_CONDITIONS = "计价条件";
    public static final String FIELD_RAW_NOTE = "rawNote";
    public static final String LABEL_RAW_NOTE = "原始计价备注";
    public static final String FIELD_ATTACHMENTS = "attachments";
    public static final String LABEL_ATTACHMENTS = "凭证附件";
    public static final String FIELD_SOURCE = "source";
    public static final String LABEL_SOURCE = "来源";

    /** mapper @Param 参数名 */
    public static final String PARAM_ID = "id";
    public static final String PARAM_CODE = "code";
    public static final String PARAM_IDS = "ids";

    private InquiryConstants() {
    }
}
