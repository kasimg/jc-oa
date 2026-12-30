package com.jc.oa.accounting;

/**
 * 项目全期预估与经营核算常量 (operating-accounts ticket 07):
 * 读键/写点/收入支出类别/人工确认项/经营核算状态 (state-texts.json project.accounting_state 同词面)/
 * 经营结果判定/留痕触发文案单点。
 */
public final class ProjectAccountingConstants {

    /** 项目全期预估与经营核算读键 (行带 proj 走项目并集裁行; 字段级收入侧 HIDE, 支出侧 VISIBLE) */
    public static final String KEY_FORECAST = "projectForecast";
    /** 维护预估/剩余调整/核算确认写点 (挂 page:project; 财务/商务/三总监/管理员持有) */
    public static final String EDIT_POINT = "projectForecast.edit";

    public static final String DOMAIN = "accounting";

    /** 预估类别 (prj_forecast_original / prj_forecast_adjustment.kind) */
    public static final String KIND_REVENUE = "revenue";
    public static final String KIND_EXPENSE = "expense";
    public static final String KIND_REVENUE_TEXT = "收入";
    public static final String KIND_EXPENSE_TEXT = "支出";

    /** 人工确认项 (prj_accounting_confirm.item) */
    public static final String ITEM_REVENUE = "revenue";
    public static final String ITEM_SUPPLIER_COST = "supplier_cost";
    public static final String ITEM_OTHER_EXPENSE = "other_expense";
    public static final String ITEM_REVENUE_TEXT = "收入";
    public static final String ITEM_SUPPLIER_COST_TEXT = "供应商成本";
    public static final String ITEM_OTHER_EXPENSE_TEXT = "其他费用";

    /** 经营核算状态码 (state-texts.json project.accounting_state 族) 与展示词 */
    public static final String STATE_RUNNING = "running";
    public static final String STATE_PENDING = "pending";
    public static final String STATE_COMPLETED = "completed";
    public static final String STATE_RUNNING_TEXT = "执行中";
    public static final String STATE_PENDING_TEXT = "待核算完成";
    public static final String STATE_COMPLETED_TEXT = "核算完成";

    /** 经营结果判定 (确认收支是否完整/是否结算缺失, 避免把缺失应收当零元判亏损) */
    public static final String RESULT_PENDING = "pending";
    public static final String RESULT_PENDING_TEXT = "待确认";
    public static final String RESULT_SETTLEMENT_MISSING = "settlement_missing";
    public static final String RESULT_SETTLEMENT_MISSING_TEXT = "结算缺失";
    public static final String RESULT_PROFIT = "profit";
    public static final String RESULT_PROFIT_TEXT = "盈利";
    public static final String RESULT_LOSS = "loss";
    public static final String RESULT_LOSS_TEXT = "亏损";
    public static final String RESULT_EVEN = "even";
    public static final String RESULT_EVEN_TEXT = "持平";

    /** 重算触发原因 (业务时间线 reason 单点) */
    public static final String TRIGGER_CUSTOMER_SETTLE = "客户结算补录或更正";
    public static final String TRIGGER_SUPPLIER_SETTLED = "供应商结算已结算";
    public static final String TRIGGER_SUPPLIER_REJECT = "供应商结算已回退";
    public static final String TRIGGER_REIM_APPROVED = "报销终审通过计入其他应付";
    public static final String TRIGGER_REIM_REJECT = "报销状态回退";
    public static final String TRIGGER_REIM_MONTH = "报销费用归属月调整";
    public static final String TRIGGER_EXPENSE_SAVE = "费用登记";
    public static final String TRIGGER_EXPENSE_ATTRIBUTE = "费用归属调整";
    public static final String TRIGGER_EXPENSE_CORRECT = "费用更正";
    public static final String TRIGGER_EXPENSE_REFUND = "费用退款";
    public static final String TRIGGER_EXPENSE_LINK = "费用关联凭证";
    public static final String TRIGGER_BASE_INTERNAL_SETTLE = "基地内部结算维护或更正";
    public static final String TRIGGER_PROJECT_ADVANCE = "项目状态推进";
    public static final String TRIGGER_PROJECT_TERMINATE = "项目状态终止";
    public static final String TRIGGER_PROJECT_RECYCLE = "项目状态逆流转";

    /** 留痕单据类型 (TrailDocTypeEnum 同值; 客户敏感侧, 非金额角色时间线整类不发) */
    public static final String DOC_TYPE = "project_accounting";

    private ProjectAccountingConstants() {
    }
}
