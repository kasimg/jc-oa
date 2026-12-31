package com.jc.oa.ar;

/**
 * AR 域共享常量 (权限点 / JSON 键), 收编自散落字面量 (改进文档⑥, 2026-10-11 刀)。
 */
public final class ArConstants {

    /** 权限点: AR 工作台入口 */
    public static final String ENTRY = "ar.entry";
    /** 权限点: 销项开票 */
    public static final String INVOICE_POINT = "ar.invoice";
    /** 权限点: 确认收款 */
    public static final String RECEIPT_POINT = "ar.receipt";
    /** 权限点: 催收记录 */
    public static final String DUNNING_POINT = "dunning";
    /** 权限点: 客户名称映射查看 (ADR 0027 工单 03) */
    public static final String CUSTOMER_MAP_VIEW_POINT = "act:customer.map.view";

    /** log 表动作码 (fin_ar_log/fin_cust_map_log/fin_invoice_log 共用值域; ArLogWriter.CREATE 为 ar_log 自用别名) */
    public static final String CREATE = "CREATE";
    public static final String UPDATE = "UPDATE";

    /** sys_field_data.biz 列 JSON 内业务 id 键 */
    public static final String BIZ_ID = "bizId";

    /** 客户结算单附件载体 biz_object (sys_field_data, 契约 §5-C1; 写走 SysFieldCarrierWriteService) */
    public static final String SETTLE_FILE_OBJ = "fin_receivable";

    /** 发号域码 (ArNextCodeContributor 的 domain 值域) */
    public static final String DOMAIN_AR = "ar";

    /** AR 读键 (读端点壳/留痕共用) */
    public static final String KEY_RECEIVABLES = "receivables";
    public static final String KEY_INVOICES = "invoices";
    public static final String KEY_CUST_MAP = "custMap";
    /** 客户回款到账记录读键 (reconcile ticket 05; scope=mine 按项目并集裁行) */
    public static final String KEY_RECEIPTS = "receipts";

    /** 应收单号前缀 (AR-yymm-NN 月内递增, CodeNumbers 口径) */
    public static final String AR_CODE_PREFIX = "AR-";

    /** 附件行 id 前缀 (AF + 时间戳 + 序号, 前端 mock 同款) */
    public static final String FILE_CODE_PREFIX = "AF";

    /** mapper @Param 参数名 (#{} 引用同名) */
    public static final String DATA = "data";
    public static final String WHO = "who";
    public static final String ID = "id";
    public static final String IDS = "ids";
    public static final String DOMAIN_INVOICE = "invoice";

    /** sys_field_data JSONB 附件组键 (客户结算单 files; 与 FileStore.Stored 同形) */
    public static final String FILE_ID = "id";
    public static final String FILE_NAME = "name";
    public static final String FILE_SIZE = "size";
    public static final String FILE_AT = "at";
    public static final String FILE_PATH = "path";

    /** 应收状态值域中文 (V16 列注释: 0 整理中 1 已录入 2 已回款) */
    public static final String REC_ORGANIZING = "整理中";
    public static final String REC_ENTERED = "已录入";
    public static final String REC_PAID = "已回款";

    /** 应收状态数值值域 (V16:46 列注释 + ck_fin_receivable_status; 与上方 REC_* 中文按序对应) */
    public static final int REC_STATUS_ORGANIZING = 0;
    public static final int REC_STATUS_ENTERED = 1;
    public static final int REC_STATUS_PAID = 2;

    /** 发票方向值域中文 (V16: 1 销项 2 进项) */
    public static final String INV_OUT = "销项";
    public static final String INV_IN = "进项";

    /** 收款态值域中文 (V16: 0 未收款 1 已收款 2 红冲) */
    public static final String PAY_UNPAID = "未收款";
    public static final String PAY_PAID = "已收款";
    public static final String PAY_RED_OFF = "红冲";

    /** 抵扣值域中文 (V16: 1 全额抵扣 2 不抵扣 3 待认证) */
    public static final String DEDUCT_FULL = "全额抵扣";
    public static final String DEDUCT_NONE = "不抵扣";
    public static final String DEDUCT_PENDING = "待认证";

    /** 催收方式值域中文 (V16: 1 电话 2 邮件 3 企微 4 上门; way 文案照前端 mock「企业微信」) */
    public static final String METHOD_PHONE = "电话";
    public static final String METHOD_MAIL = "邮件";
    public static final String METHOD_WECOM = "企业微信";
    public static final String METHOD_VISIT = "上门";

    /** 项目推进留痕动作词 (状态值域中文单源 {@link com.jc.oa.project.ProjectConstants#PRJ_TRIAL} 族) */
    public static final String LOG_INVOICE_ADVANCE = "AR 开票并生成待收款";
    public static final String LOG_RECEIVE_ADVANCE = "AR 确认收款";

    /** 技术告警文案 */

    /** 回款来源值域 (V358 fin_receivable_receipt.source): 单笔确认 / 批量确认 */
    public static final String RECEIPT_SOURCE_SINGLE = "SINGLE";
    public static final String RECEIPT_SOURCE_BATCH = "BATCH";

    /** 发票结算关联状态 (读侧派生: 无关联结算期=待关联结算, 已有有效关联=已关联) */
    public static final String LINK_STATUS_PENDING = "待关联结算";
    public static final String LINK_STATUS_LINKED = "已关联";

    /** 发票票种值域 (AR-0005 表单校验) */
    public static final String INV_TYPE_SPECIAL = "专票";
    public static final String INV_TYPE_NORMAL = "普票";

    /** 发票税率档值域 (前端 INV_TAX_RATES 逐字) */
    public static final String TAX_13 = "13%";
    public static final String TAX_9 = "9%";
    public static final String TAX_6 = "6%";
    public static final String TAX_3 = "3%";
    public static final String TAX_1 = "1%";
    /** 销项发票号前缀 (抓包字面量) */
    public static final String INV_NO_PREFIX = "25********";
    public static final String PCT_SIGN = "%";
    public static final String SEP_DASH = "-";

    private ArConstants() {
    }
}
