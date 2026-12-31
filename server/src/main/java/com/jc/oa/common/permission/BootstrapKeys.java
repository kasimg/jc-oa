package com.jc.oa.common.permission;

/**
 * bootstrap tables 跨域键名契约 (贡献者 / ScopeRules / 收窄链共用),
 * 收编自散落字面量 (改进文档⑥, 2026-10-11 刀)。
 */
public final class BootstrapKeys {

    public static final String PROJECTS = "projects";
    public static final String SETTLE_APPLIES = "settleApplies";
    /** 结算记录按发起人隔离读口 (2026-12-14; policy denyBases=supplier, scope=serverFiltered) */
    public static final String MY_SETTLE_APPLIES = "mySettleApplies";
    /** 项目页签读口 (2026-12-17 数据域页签权限; policy denyBases=supplier, scope=serverFiltered) */
    public static final String PROJECT_TABS = "projectTabs";
    /** 客户结算读口 (2026-12-18; denyBases=supplier, scope=serverFiltered; 服务闸 requireBizViewer) */
    public static final String SETTLE_CUSTOMER = "settleCustomer";
    /** 客户结算月份列表读口 (2026-12-22 客户对账改版; denyBases=supplier, scope=serverFiltered; 服务闸 requireBizViewer) */
    public static final String SETTLE_CUSTOMER_MONTHS = "settleCustomerMonths";
    /** PM 视角结算聚合读口 (2026-12-18; denyBases=supplier, scope=serverFiltered) */
    public static final String SETTLE_PROJECT_SUMMARY = "settleProjectSummary";
    /** 商务视角结算聚合读口 (2026-12-18; denyBases=supplier, scope=serverFiltered; 服务闸 requireBizViewer) */
    public static final String SETTLE_BIZ_SUMMARY = "settleBizSummary";
    public static final String SETTLE_BILLS = "settleBills";
    /** 结算单分签读口 (tab=biz|all, 无 mine 签; policy denyBases=supplier, scope=serverFiltered) */
    public static final String SETTLE_BILL_TABS = "settleBillTabs";
    public static final String URGE_LOGS = "urgeLogs";
    public static final String SUPPLIERS = "suppliers";
    public static final String CUSTOMERS = "customers";
    /** 客户页签读口 (ADR 0027 工单 03; policy denyBases=supplier, scope=serverFiltered) */
    public static final String CUSTOMER_TABS = "customerTabs";
    public static final String CONTRACTS = "contracts";
    /** 合同页签读口 (ADR 0027 工单 04; policy denyBases=supplier, scope=serverFiltered) */
    public static final String CONTRACT_TABS = "contractTabs";
    /** 报销页签读口 (ADR 0027 工单 04; policy denyBases=supplier, scope=serverFiltered) */
    public static final String REIM_TABS = "reimTabs";
    public static final String MESSAGES = "messages";
    public static final String DICT = "DICT";
    /** 字典类型目录 (CT1: code+name, 前端 DICT_ROWS 常量外的新建类型靠它补行) */
    public static final String DICT_TYPES = "dictTypes";
    public static final String CHANNELS = "channels";
    public static final String CONFIG = "config";
    /** 环节计价配置面 (客户环节字典 / 因子池 / 组合模板库; 2026-12-15 三层大改) */
    public static final String PRICING_CONFIG = "pricingConfig";
    /** 统一业务时间线读口 (ticket 02; scope=mine 项目并集裁行 + 供应商 self 白名单, 服务内再做客户敏感侧裁行) */
    public static final String BIZ_TIMELINE = "bizTimeline";
    /** 项目×月供应商应付/实付(项目口径)/未付清余额读口 (ticket 06; scope=mine 项目并集裁行, 供应商整键不发) */
    public static final String SETTLE_PAYABLE_ROWS = "settlePayableRows";
    /** 供应商×打款主体实际未付余额与三级组成读口 (ticket 06; scope=serverFiltered, 供应商 self 只看本家) */
    public static final String SETTLE_SUPPLIER_BALANCES = "settleSupplierBalances";

    // B9b 聚合退役登记: 响应壳四键 tables/columnAcl/serverTime/directory 随 GET /api/bootstrap
    // 删除 —— 读一律走各域 GET /api/<键> 端点壳 {rows, hiddenColumns}; directory 独立口
    // GET /api/directory (DirectoryController), serverTime 前端零消费 (B1a 勘察) 不再下发

    private BootstrapKeys() {
    }
}
