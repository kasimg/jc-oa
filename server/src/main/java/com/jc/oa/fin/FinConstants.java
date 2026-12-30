package com.jc.oa.fin;

/**
 * 财务域共享常量 (权限点 / JSON 键 / SQL 片段 / 业务词), 收编自散落字面量 (改进文档⑥, 2026-10-11 刀)。
 */
public final class FinConstants {

    /** 权限点: 银行流水导入 */
    public static final String BANK_IMPORT_POINT = "bank.import";
    /** 权限点: 报销科目树 */
    public static final String EXP_TREE_POINT = "exp.tree";
    /** 权限点: 流水规则维护 */
    public static final String BANK_RULE_POINT = "bank.rule";
    /** 权限点: 流水匹配 */
    public static final String FLOW_MATCH_POINT = "flow.match";
    /** 权限点: 报销科目映射 */
    public static final String EXP_MAP_POINT = "exp.map";
    /** 权限点: 共管账户 */
    public static final String COACCT_EDIT_POINT = "coacct.edit";

    public static final String CODE = "code";
    public static final String NODE_ID = "nodeId";
    /** sys_field_data 行读取 SQL 前缀 (FinFieldDataRefMapper 拼接共用) */

    /** 业务词: 补认 / 普通账户 */
    public static final String MAKEUP = "补认";
    public static final String NORMAL_ACCOUNT = "普通账户";
    /** co_account.kind 2 (V18 ck_co_account_kind) */
    public static final String REPAY_ACCOUNT = "还款账户";

    /** bank_flow.dir 值域 (V19) */
    public static final String DIR_IN = "收入";
    public static final String DIR_OUT = "支出";

    /** 解析规则占位列名 (V19 date_col/payee_col NOT NULL, 规则表单无此输入) */
    public static final String DEFAULT_DATE_COL = "交易日期";
    public static final String DEFAULT_PAYEE_COL = "对方户名";

    /** 核销类型值域与 mode 链词 (V19; WriteOffRequest kind 与 BankFactory modeOf 共用) */
    public static final String KIND_NO_DOC = "无单据";
    public static final String KIND_SETTLE_PAY = "结算付款";
    public static final String KIND_EXPENSE_PAY = "费用付款";
    public static final String MODE_SETTLE_CHAIN = "结算链";
    public static final String MODE_REIM_CHAIN = "报销链";
    public static final String MODE_EXPENSE_CHAIN = "费用链";
    public static final String MODE_FALLBACK = "兜底·非项目支出";
    public static final String MODE_FIN_ATTACH = "财务补挂";

    /** bank_pull_batch.state 值域中文 (V19: 0 待确认 1 已落表 2 已剔除) */
    public static final String BATCH_PENDING = "待确认";
    public static final String BATCH_POSTED = "已落表";
    public static final String BATCH_EXCLUDED = "已剔除";

    /** bank_pull_batch.state 数值值域 (V19:78 列注释 0 待确认 1 已落表 2 已作废; 与上方 BATCH_* 中文按序对应) */
    public static final int BATCH_STATE_PENDING = 0;
    public static final int BATCH_STATE_POSTED = 1;
    public static final int BATCH_STATE_EXCLUDED = 2;

    /** bank_flow.direction 数值值域 (V19:98 列注释 1 支出 2 收入; FinMapping.DIR_TEXT 下标即真值) */
    public static final int FLOW_DIRECTION_OUT = 1;
    public static final int FLOW_DIRECTION_IN = 2;

    /** 流水核销态现算词 (FinQueryService 读侧 state) */
    public static final String WRITE_OFF_TODO = "待核销";
    public static final String WRITE_OFF_DONE = "已核销";

    /** cost.source 值域中文 (前端 CostSource; 0/未知兜底补认) */
    public static final String SOURCE_SETTLE = "结算";
    public static final String SOURCE_REIM = "报销";
    public static final String SOURCE_SALARY = "工资";

    /** 公司账户留痕词与字段标签 (CO_ACCT_FIELDS 照前端逐字) */
    public static final String LOG_CREATE = "新建";
    public static final String LABEL_PAYER = "公司主体";
    public static final String LABEL_BANK = "开户银行";
    public static final String LABEL_ACCT_NO = "银行账号";
    public static final String LABEL_KIND = "账户类型";

    /** 单据分类挂点标题与空指占位 (ExpConfigWriteService HookDef / 前端 checkHooks 同句) */
    public static final String HOOK_SETTLE_TITLE = "结算挂点";
    public static final String HOOK_SALARY_TITLE = "工资挂点";
    public static final String HOOK_EMPTY = "（空）";

    /** 技术告警文案 */

    /** JSONB 空数组字面量 (match_cols 缺省 / aux 无值落表) */
    public static final String JSON_EMPTY = "[]";

    /** 行编号格式与段词 (BA-01/BF-015/PR-01 照 mock 同宽; IB-YYMM-NNN 序号三位) */
    public static final String FMT_ACCOUNT_CODE = "BA-%02d";
    public static final String FMT_FLOW_CODE = "BF-%03d";
    public static final String FMT_RULE_CODE = "PR-%02d";
    public static final String FMT_BATCH_SEQ = "%03d";

    /** 编码段词 (支出分类树 E 前缀 / 段分隔横线 / 备注映射 M 前缀) */
    public static final String NODE_PREFIX = "E";
    public static final String SEP_DASH = "-";
    public static final String ROW_PREFIX_NOTE_MAP = "M";

    /** 拼接分隔符 (账户串中点 / 流水引用竖线 / 展示路径斜杠 / aux 项 plain 斜杠) */
    public static final String SEP_DOT = " · ";
    public static final String SEP_BAR = "|";
    public static final String SEP_SLASH = " / ";
    public static final String SEP_PATH = "/";

    /** 账号归一化正则 (去空格与横线, 前端 coAcctNorm 同式) */
    public static final String RE_NORMALIZE_NO = "[\\s-]";
    /** 行编号去头段正则 (BF-015 → 015) */
    public static final String RE_STRIP_HEAD = "^[^-]*-";

    /** 载体 rows 载荷模板 (借 sysadmin 载体存批行数) */
    public static final String FMT_CARRIER_ROWS = "{\"rows\":%d}";

    /** 挂点留痕 what 模板 (「结算挂点：全路径 → 全路径」) */
    public static final String FMT_HOOK_LOG = "%s：%s → %s";

    /** bootstrap 出参 Map 键补集 (FinQueryService 现算行) */
    public static final String KEY_SOURCE = "source";
    public static final String KEY_ID = "id";
    public static final String KEY_NAME = "name";
    public static final String KEY_ENTITY = "entity";
    public static final String KEY_BANK = "bank";
    public static final String KEY_RULE = "rule";
    public static final String KEY_MONTH_IN = "monthIn";
    public static final String KEY_MONTH_OUT = "monthOut";
    public static final String KEY_BALANCE = "balance";
    public static final String KEY_ROWS = "rows";

    /** cost_hook 挂点键 (费用树写端点登记 / 读端点现查共用) */
    public static final String HOOK_SETTLE = "settle";
    public static final String HOOK_SALARY = "salary";

    /** fin 域域名标识与十读键 (读端点/留痕共用; finCashExpense = 看板后台化聚合键, 2026-11-07) */
    public static final String DOMAIN = "fin";
    public static final String KEY_COSTS = "costs";
    public static final String KEY_BANK_ACCOUNTS = "bankAccounts";
    public static final String KEY_BANK_FLOWS = "bankFlows";
    public static final String KEY_BANK_RULES = "bankRules";
    public static final String KEY_BANK_BATCHES = "bankBatches";
    public static final String KEY_EXP_TREE = "expTree";
    public static final String KEY_EXP_MAP = "expMap";
    public static final String KEY_COST_HOOK = "costHook";
    public static final String KEY_CO_ACCOUNTS = "coAccounts";
    public static final String KEY_FIN_CASH_EXPENSE = "finCashExpense";

    /** finCashExpense 行 src 词 (web PaidExpRow.src 前两腿逐字; 合计行由前端折成 map 不进行集) */
    public static final String CASH_SRC_WRITE_OFF = "流水核销";
    public static final String CASH_SRC_UNDOC = "无单据补认";
    public static final String CASH_SRC_DOC_MOUNT = "单据挂载";
    public static final String CASH_SRC_DOC_TOTAL = "核销合计";
    /** 工资类流水判据 (biz/bank isSalaryFlow 同源: summary 词面 + 挂点 E1-1, 两腿只认后者的键) */
    public static final String SALARY_NODE = "E1-1";
    /** 工资类 summary 词面 (web /工资|代发/ 正则两词拆字面) */
    public static final String SALARY_SUMMARY_WORD = "工资";
    public static final String SALARY_SUMMARY_WORD2 = "代发";

    /** 拉批编号前缀 (IB-YYMM-NNN, 撞号 uk 兜底) */
    public static final String BATCH_CODE_PREFIX = "IB-";

    /** 核销 alloc 行三键 (BankFactory 写 / FinQueryService 读共用) */
    public static final String PROJECT_ID = "projectId";
    public static final String PROJECT_NAME = "projectName";
    public static final String AMOUNT = "amount";
    public static final String MONTH = "month";

    /** 共管账户编号前缀 (CA + 自增 id) */
    public static final String CO_ACCT_PREFIX = "CA";

    /** 账户留痕 diff 四键 (co_acct_log.detail JSONB trio 形状) */
    public static final String FIELD = "field";
    public static final String FROM = "from";
    public static final String TO = "to";

    /** 导入批次「行数」载体 biz_object (挪自 FinMapping) */
    public static final String BATCH_CARRIER = "bank_pull_batch";

    /** mapper @Param 参数名 (#{} 引用同名) */
    public static final String PREFIX = "prefix";
    public static final String BIZ_OBJECT = "bizObject";
    public static final String BIZ_ID = "bizId";

    private FinConstants() {
    }
}
