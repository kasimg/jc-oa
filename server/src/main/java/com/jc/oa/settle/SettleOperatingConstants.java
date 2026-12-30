package com.jc.oa.settle;

import java.util.List;

/**
 * 经营总览与多维经营分析常量 (operating-accounts ticket 08):
 * 读键 operatingOverview (总览/汇总, scope=mine 项目并集裁行) 与 operatingAnalysis (多维分析, serverFiltered 域内裁行);
 * 统计期类型/视图/维度/异常分类/费用独立列示词面; 全期预估不逐月叠加。
 */
public final class SettleOperatingConstants {

    /** 经营总览/汇总读键 (项目行 scope=mine 按 proj 裁行; 字段级客户侧金额 HIDE) */
    public static final String KEY_OVERVIEW = "operatingOverview";
    /** 多维经营分析读键 (行裁与范围在服务内做; 供应商门户整键不发; 字段级客户侧金额 HIDE) */
    public static final String KEY_ANALYSIS = "operatingAnalysis";

    /** 经营总览菜单/页面点 (ticket 08 预埋, 供 ticket 09 Web 接路由) */
    public static final String MENU_PERM = "menu:operating";
    public static final String PAGE_PERM = "page:operating";

    /** 统计期类型 */
    public static final String PERIOD_MONTH = "month";
    public static final String PERIOD_QUARTER = "quarter";
    public static final String PERIOD_YEAR = "year";
    public static final String PERIOD_CUSTOM = "custom";
    public static final String PERIOD_PROJECT = "project";

    /** 经营核算状态筛选值 (来自 ticket 07 三态; 与 project.accounting_state 同词面) */
    public static final List<String> ACCOUNTING_STATES = List.of("running", "pending", "completed");

    /** 读键: 个人保存视图 (GET /api/operatingSavedViews, 仅返回当前会话用户行) */
    public static final String KEY_SAVED_VIEWS = "operatingSavedViews";
    /** 写点: 个人保存视图新增/重命名/删除 (POST /api/operatingView/*) */
    public static final String VIEW_POINT = "operating.view";
    /** 写点: 导出当前经营看板视图 (POST /api/operating/export) */
    public static final String EXPORT_POINT = "operating.export";

    /** 全期预估标识 (不逐月叠加) */
    public static final String FORECAST_SCOPE_FULL = "full_period";
    public static final String FORECAST_LABEL_FULL = "项目全期";

    /** 视图 */
    public static final String VIEW_PROJECT_PNL = "projectPnl";
    public static final String VIEW_CUSTOMER_CONTRIBUTION = "customerContribution";
    public static final String VIEW_SUPPLIER_SPEND = "supplierSpend";
    public static final String VIEW_FUNDING_GAP = "fundingGap";
    public static final String VIEW_ABNORMAL = "abnormal";
    public static final String VIEW_TREND = "trend";
    public static final String VIEW_COST_COMPOSITION = "costComposition";
    public static final List<String> VIEWS = List.of(VIEW_PROJECT_PNL, VIEW_CUSTOMER_CONTRIBUTION,
            VIEW_SUPPLIER_SPEND, VIEW_FUNDING_GAP, VIEW_ABNORMAL, VIEW_TREND, VIEW_COST_COMPOSITION);

    /** 维度 */
    public static final String DIM_PROJECT = "project";
    public static final String DIM_CUSTOMER = "customer";
    public static final String DIM_SUPPLIER = "supplier";
    public static final String DIM_INDUSTRY = "industry";
    public static final String DIM_OWNER = "owner";
    public static final String DIM_EXPENSE = "expense";
    public static final List<String> DIMENSIONS = List.of(DIM_PROJECT, DIM_CUSTOMER, DIM_SUPPLIER,
            DIM_INDUSTRY, DIM_OWNER, DIM_EXPENSE);

    /** 异常四类 (明确分开; 约定期限内待收保留为待办, 不计逾期) */
    public static final String ABNORMAL_LOSS = "loss";
    public static final String ABNORMAL_COST_OVER = "cost_over";
    public static final String ABNORMAL_OVERDUE = "overdue";
    public static final String ABNORMAL_SETTLEMENT_MISSING = "settlement_missing";
    public static final String ABNORMAL_LOSS_TEXT = "亏损";
    public static final String ABNORMAL_COST_OVER_TEXT = "成本超预期";
    public static final String ABNORMAL_OVERDUE_TEXT = "回款逾期";
    public static final String ABNORMAL_SETTLEMENT_MISSING_TEXT = "结算缺失";
    public static final List<String> ABNORMAL_ORDER = List.of(ABNORMAL_LOSS, ABNORMAL_COST_OVER,
            ABNORMAL_OVERDUE, ABNORMAL_SETTLEMENT_MISSING);

    /** 待归属费用/公司公共费用/内部基地成本独立列示键与词面 (属成本构成/expense 维度) */
    public static final String EXPENSE_PENDING = "pending";
    public static final String EXPENSE_PUBLIC = "public";
    public static final String EXPENSE_INTERNAL_BASE = "internalBase";
    public static final String EXPENSE_PENDING_TEXT = "待归属费用";
    public static final String EXPENSE_PUBLIC_TEXT = "公司公共费用";
    public static final String EXPENSE_INTERNAL_BASE_TEXT = "内部基地成本";

    /** 历史归属未知 (负责人/行业) 的待核实展示词 (与 reconcile.verify_state 同词面) */
    public static final String VERIFY_TEXT = "待核实";

    private SettleOperatingConstants() {
    }

    public static String abnormalText(String code) {
        if (ABNORMAL_LOSS.equals(code)) {
            return ABNORMAL_LOSS_TEXT;
        }
        if (ABNORMAL_COST_OVER.equals(code)) {
            return ABNORMAL_COST_OVER_TEXT;
        }
        if (ABNORMAL_OVERDUE.equals(code)) {
            return ABNORMAL_OVERDUE_TEXT;
        }
        if (ABNORMAL_SETTLEMENT_MISSING.equals(code)) {
            return ABNORMAL_SETTLEMENT_MISSING_TEXT;
        }
        return "";
    }

    public static int abnormalOrder(String code) {
        int index = ABNORMAL_ORDER.indexOf(code);
        return index < 0 ? ABNORMAL_ORDER.size() : index;
    }
}
