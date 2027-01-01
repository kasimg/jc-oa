package com.jc.oa.pricinghistory;

import java.util.Set;

/**
 * 历史计价台账常量 (operating-accounts ticket 06): 读键/写点/侧别/记录类型/来源单据/缺失码/默认文案单源.
 * 客户侧与执行侧独立计量独立留存; 历史只追加, 现价变化不改写旧账.
 */
public final class PricingHistoryConstants {

    /** 读键: 历史计价台账列表与详情 (GET /api/pricingHistory) */
    public static final String READ_KEY = "pricingHistory";
    /** 旧基线 denyBases 拦截 (ADR 0028 零漂移恢复): base=employee 与 hr 整键 rows=null */
    public static final Set<String> DENY_BASES = Set.of("employee", "hr");
    /** 写点: 导出历史计价台账当前筛选结果 (POST /api/pricingHistory/export) */
    public static final String EXPORT_POINT = "pricingHistory.export";
    /** 表名 (实体 @TableName 同源) */
    public static final String TABLE = "pricing_history";

    /** 侧别: 客户侧 / 执行侧 */
    public static final String SIDE_CUSTOMER = "customer";
    public static final String SIDE_EXECUTION = "execution";

    /** 记录类型 */
    public static final String KIND_INQUIRY = "inquiry_quote";
    public static final String KIND_CUSTOMER_PRICING = "customer_pricing";
    public static final String KIND_CUSTOMER_SETTLEMENT = "customer_settlement";
    public static final String KIND_CUSTOMER_GROSS = "customer_settlement_gross";
    public static final String KIND_EXECUTION_DETAIL = "execution_detail";
    public static final String KIND_SUPPLIER_REFERENCE = "supplier_reference";
    public static final String KIND_SUPPLIER_REMOVED = "supplier_removed";
    public static final String KIND_BASE_REFERENCE = "base_reference";
    public static final String KIND_EXECUTION_SETTLEMENT = "execution_settlement";
    public static final String KIND_PRICE_CHANGE = "price_change";

    /** 来源单据类型 (可追溯原单) */
    public static final String DOC_INQUIRY = "inquiry_quote";
    public static final String DOC_PROJECT_PRICING = "project_pricing";
    public static final String DOC_CUSTOMER_SETTLEMENT = "customer_settlement";
    public static final String DOC_SETTLE_APPLY = "settle_apply";

    /** 调价字段 */
    public static final String PRICE_FIELD_AR = "ar_price";
    public static final String PRICE_FIELD_EXEC_REF = "exec_ref_price";

    /** 缺失标记: 未知的旧价/取价来源/归属显式标缺, 不用当前配置补填 */
    public static final String MISSING_PROJECT = "project";
    public static final String MISSING_INDUSTRY = "industry";
    public static final String MISSING_OWNER = "owner";
    public static final String MISSING_AR_PRICE = "ar_price";
    public static final String MISSING_CUSTOMER_SETTLE_PRICE = "customer_settle_price";
    public static final String MISSING_QTY = "qty";
    public static final String MISSING_CUSTOMER_PRICING = "customer_pricing_ownership";
    public static final String MISSING_EXEC_REF_PRICE = "exec_ref_price";
    public static final String MISSING_PRICE_SOURCE = "price_source";
    public static final String MISSING_APPLICABLE_PERIOD = "applicable_period";
    public static final String MISSING_CUSTOMER_ARCHIVE = "customer_archive";
    public static final String MISSING_OWNERSHIP = "ownership";

    /** 取价依据词 */
    public static final String BASIS_SUPPLIER_RANGE = "供应商时段参考价";
    public static final String BASIS_PROJECT_REF = "项目执行参考价";
    public static final String BASIS_SETTLEMENT_HISTORY = "结算单历史参考价";
    public static final String BASIS_CUSTOMER_PRICING = "项目承接报价";
    public static final String BASIS_INQUIRY = "询报价记录";
    public static final String BASIS_SUPPLIER_FLAT = "供应商参考价";
    public static final String BASIS_BASE_REF = "基地参考价";
    public static final String BASIS_UNKNOWN = "未知";

    /** 默认变更原因 (历史计价配置维护无单独原因字段时使用) */
    public static final String REASON_PROJECT_PRICING = "项目计价维护";
    public static final String REASON_SUPPLIER_PRICING = "维护计价明细";
    public static final String REASON_EXEC_UNIT_RESET = "执行计价明细修改计价单位清空供应商参考价";
    public static final String REASON_EXEC_BASE_UNIT_RESET = "执行计价明细修改计价单位清空基地参考价";
    public static final String REASON_BASE_MOUNT = "挂载基地";
    public static final String REASON_BASE_UNMOUNT = "取消挂载基地";
    public static final String REASON_BASE_PRICING = "维护基地执行参考价";
    public static final String REASON_PARTY_ADD = "新增供应商";
    public static final String REASON_RANGE_ADD = "新增价格区间";
    public static final String REASON_RANGE_EDIT = "编辑价格区间";
    public static final String REASON_RANGE_DEL = "删除价格区间";
    public static final String REASON_INQUIRY_UPDATE = "询报价修改";
    public static final String REASON_CUSTOMER_SETTLEMENT = "客户结算保存";
    public static final String REASON_EXECUTION_SETTLEMENT = "执行结算";

    /** 来源单据码前缀 */
    public static final String INQUIRY_CODE_PREFIX = "INQ-";
    public static final String CUSTOMER_SETTLEMENT_CODE_PREFIX = "CS-";
    public static final String LINE_REF_CUSTOMER_PRICING = "cp:";
    public static final String LINE_REF_EXECUTION_DETAIL = "ed:";
    public static final String LINE_REF_SUPPLIER_RANGE = "sr:";
    public static final String LINE_REF_BASE_REF = "br:";
    public static final String LINE_REF_CUSTOMER_SETTLEMENT_LINE = "csl:";
    public static final String LINE_REF_GROSS = "gross";
    public static final String LINE_REF_EXECUTION_SETTLEMENT_LINE = "sal:";
    public static final String LINE_REF_INQUIRY = "self";

    /** 供应商挂载移除事件词 (ADR-0014) */
    public static final String EVENT_PARTY_REMOVE = "party_remove";

    /** 执行结算事件词 */
    public static final String EVENT_CREATE = "CREATE";
    public static final String EVENT_SUBMIT = "SUBMIT";
    public static final String EVENT_DRAFT_SUBMIT = "DRAFT_SUBMIT";
    public static final String EVENT_RESUBMIT = "RESUBMIT";
    public static final String EVENT_APPROVE = "APPROVE";
    public static final String EVENT_CONFIRM = "CONFIRM";
    public static final String EVENT_SETTLE = "SETTLE";

    /** 允许查看客户侧记录的角色基线 (其余角色只看执行侧) */
    public static final java.util.List<String> CUSTOMER_SIDE_BASES = java.util.List.of(
            "business", "finance", "admin", "bdirector", "gm", "pdirector", "odirector");

    /** 行数据完整性: dedup_key 列宽上限 */
    public static final int DEDUP_KEY_MAX = 255;
    public static final int TEXT_DEFAULT_MAX = 200;
    public static final int REASON_MAX = 500;
    public static final int NOTE_MAX = 2000;

    private PricingHistoryConstants() {
    }
}
