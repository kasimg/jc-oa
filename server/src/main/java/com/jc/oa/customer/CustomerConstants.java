package com.jc.oa.customer;

import java.math.BigDecimal;

/**
 * 客户域共享常量 (权限点 / bootstrap 桥键 / 留痕字段键), 收编自散落字面量。
 * 桥键名 = docs/api-samples/customers-bootstrap.json 抓包契约, 改键 = 改前端契约。
 */
public final class CustomerConstants {

    /** 权限点: 客户档案编辑 */
    public static final String CUSTOMER_EDIT_POINT = "customer.edit";
    /** 权限点: 申请删除客户 (V327) */
    public static final String CUSTOMER_DELETE_POINT = "customer.delete";
    /** 权限点: 合同编辑 */
    public static final String CONTRACT_EDIT_POINT = "contract.edit";
    /** 权限点: 客户页签 — 我负责的(商务) / 全部 */
    public static final String CUSTOMER_TAB_BIZ_POINT = "act:customer.tab.biz";
    public static final String CUSTOMER_TAB_ALL_POINT = "act:customer.tab.all";
    /** 权限点: 客户名称映射查看 */
    public static final String CUSTOMER_MAP_VIEW_POINT = "act:customer.map.view";
    /** 客户页签全集与权限点模板 */
    public static final String TAB_BIZ = "biz";
    public static final String TAB_ALL = "all";
    public static final java.util.Set<String> TABS = java.util.Set.of(TAB_BIZ, TAB_ALL);
    public static final String FMT_TAB_POINT = "act:customer.tab.%s";

    /** 客户主档行键 (CustomerView 组件序 = 抓包键序; short 是 JSON 键, Java 侧组件名 shortName) */
    public static final String ID = "id";
    public static final String CODE = "code";
    public static final String NAME = "name";
    public static final String SHORT = "short";
    public static final String INDUSTRY = "industry";
    public static final String BIZ_OWNERS = "bizOwners";
    public static final String BIZ_OWNER = "bizOwner";
    public static final String CONTACT = "contact";
    public static final String PHONE = "phone";
    public static final String STATUS = "status";
    public static final String NOTE = "note";
    public static final String CREATED_AT = "createdAt";
    public static final String INVOICES = "invoices";
    public static final String PROJECTS = "projects";
    public static final String AR = "ar";

    /** 开票行键 (CustomerInvoiceView, 值恒 string) */
    public static final String TITLE = "title";
    public static final String TAX_NO = "taxNo";
    public static final String TEL = "tel";
    public static final String BANK = "bank";
    public static final String ACCT = "acct";
    public static final String ADDR = "addr";
    public static final String MAIL = "mail";

    /** customer 域域名标识与第二读键 (读端点/留痕共用) */
    public static final String DOMAIN = "customer";
    public static final String KEY_CONTRACTS = "contracts";
    public static final String KEY_CONTRACT_TABS = "contractTabs";

    /** 合同页签值域与权限点 (ADR 0027 工单 04) */
    public static final String CONTRACT_TAB_OWNER = "owner";
    public static final String CONTRACT_TAB_ALL = "all";
    public static final java.util.Set<String> CONTRACT_TABS = java.util.Set.of(CONTRACT_TAB_OWNER, CONTRACT_TAB_ALL);
    public static final String FMT_CONTRACT_TAB_POINT = "act:contract.tab.%s";
    public static final String CONTRACT_TAB_OWNER_POINT = "act:contract.tab.owner";
    public static final String CONTRACT_TAB_ALL_POINT = "act:contract.tab.all";

    /** 留痕动作词与字段键 (pushLog 首参) */
    public static final String LOG_STATUS = "status";
    public static final String LOG_CREATE = "create";
    /** 删除留痕字段键 (V327 主数据删除: old=删除前状态, new=删除原因) */
    public static final String LOG_DELETE = "delete";

    /** mapper @Param 参数名 (#{} 引用同名) */
    public static final String USER_ID = "userId";

    /** 客户状态词 (启用/停用; statusText 与取反语义共用) */
    public static final String STATUS_ON = "启用";
    public static final String STATUS_OFF = "停用";

    /** 合同列标签与缺省值 (CustomerFactory decimal/jsonArray 报错名 + kind 缺省) */
    public static final String DEFAULT_KIND = "单项合同";
    public static final String LABEL_TAX_RATE = "税率";
    public static final String LABEL_TERMS = "收款节点";
    public static final String LABEL_FILES = "附件";
    public static final String LABEL_CONTRACT_AMOUNT = "合同金额";

    /** JSONB 空数组 / 数值零渲染 / 逗号分隔 (行业名单与 owners 名单串) */
    public static final String JSON_EMPTY = "[]";
    public static final String NUM_ZERO = "0";
    public static final String SEP_COMMA = ",";

    /** 开票格式闸正则/长度 (CUS-0012, CustomerInvoiceFormatGuard 消费; 与前端 validators isUscc/isAcctNo/isInvoiceTel 同一口径) */
    public static final String RE_USCC = "[0-9A-HJ-NPQRTUWXY]{18}";
    public static final String RE_INVOICE_TEL = "[0-9+\\-]{5,20}";
    public static final String RE_DIGITS = "\\d+";
    public static final String RE_ANY_SPACE = "\\s";
    public static final int ACCT_MIN_LEN = 9;
    public static final int ACCT_MAX_LEN = 25;

    /** 合同税率上限 (百分数存法 0~100, V224 ck_cus_contract_tax_rate 同闸; 构造照红线用字符串) */
    public static final BigDecimal TAX_RATE_MAX = new BigDecimal("100");

    /** mapper @Param 名 (customerId) */
    public static final String PARAM_CUSTOMER_ID = "customerId";

    private CustomerConstants() {
    }
}
