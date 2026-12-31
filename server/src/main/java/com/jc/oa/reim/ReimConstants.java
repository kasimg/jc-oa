package com.jc.oa.reim;

/**
 * 报销域共享常量 (权限点), 收编自散落字面量 (改进文档⑥, 2026-10-11 刀)。
 */
public final class ReimConstants {

    /** 权限点: 报销打款 (/mark-paid; 发起/审批走引擎链, apply/finance/gm 三点随写端点退役) */
    public static final String PAY_POINT = "reim.pay";

    /** 权限点: 财务调整报销费用归属月 (V382; 复用既有财务审批点, 财务/管理员基线持有) */
    public static final String FINANCE_POINT = "reim.finance";

    /** reim 域域名标识与读键 (读端点/留痕共用) */
    public static final String DOMAIN = "reim";
    public static final String KEY_REIMBURSEMENTS = "reimbursements";
    public static final String KEY_REIM_TABS = "reimTabs";

    /** 报销页签值域与权限点 (ADR 0027 工单 04) */
    public static final String TAB_MINE = "mine";
    public static final String TAB_ALL = "all";
    public static final java.util.Set<String> REIM_TABS = java.util.Set.of(TAB_MINE, TAB_ALL);
    public static final String FMT_REIM_TAB_POINT = "act:reim.tab.%s";
    public static final String REIM_TAB_MINE_POINT = "act:reim.tab.mine";
    public static final String REIM_TAB_ALL_POINT = "act:reim.tab.all";

    /** 单号: BXM + 8 位 [A-Z0-9] (mock genReimId 同款; 字符表去易混位) */
    public static final String CODE_PREFIX = "BXM";
    public static final String CODE_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    /** 附件行四键 (id/name/size/type + 可选 path; 抓包形状) */
    public static final String FILE_ID = "id";
    public static final String FILE_NAME = "name";
    public static final String FILE_SIZE = "size";
    public static final String FILE_TYPE = "type";
    public static final String FILE_PATH = "path";

    /** 报销单状态值域中文 (ReimMapping STATE_TEXT; V18:142 列注释作「1 待总经理」陈旧, 0924-01 起显示名=总经办, 以此为准) */
    public static final String STATE_FIN = "待财务审批";
    public static final String STATE_GM = "待总经办审批";
    public static final String STATE_UNPAID = "待付款";
    public static final String STATE_PAID = "已付款";
    public static final String STATE_REJECTED = "已驳回";

    /** 报销单状态数值值域 (V18:142 列注释 0 待财务 1 待总经理 2 待付款 3 已付款 4 已驳回; 码表不动, 与上方 STATE_* 中文按序对应) */
    public static final int STATE_CODE_FIN = 0;
    public static final int STATE_CODE_GM = 1;
    public static final int STATE_CODE_UNPAID = 2;
    public static final int STATE_CODE_PAID = 3;
    public static final int STATE_CODE_REJECTED = 4;

    /** 费用归属值域中文 (1 项目费用 2 非项目费用 3 研发项目; V18:137 列注释作「1 项目费用 2 非项目费用」漏 3 研发, 以此为准) */
    public static final String FEE_PROJECT = "项目费用";
    public static final String FEE_NON_PROJECT = "非项目费用";
    public static final String FEE_RND = "研发项目";

    /** 引擎自定义型码位 (V238 刀3 迁引擎; hros_approval_custom_type 种子同值) */
    public static final int REIM_FORM_TYPE = 2100;

    /** 引擎撤销并入已驳回的落库词 (reim 状态机无撤销终态, 取舍已登记主计划档) */
    public static final String ENGINE_UNDO_NOTE = "发起人撤销审批单";

    // ==== 刀3 迁引擎: 引擎单 ext.ctrls 快照折值键 (词值属审批域快照契约, 单源钉在
    //      ReimEngineVocabularyTest; 红线 19b 消费域自持须配双源校验) ====
    public static final String CTRL_KEY_CTRLS = "ctrls";
    public static final String CTRL_KEY_K = "k";
    public static final String CTRL_KEY_V = "v";
    public static final String CTRL_KEY_DICT_PICK = "dictPick";
    public static final String CTRL_KEY_PROJECT = "project";
    public static final String CTRL_KEY_ENTITY_ID = "id";
    /** 明细快照顶层键与行数组键 (V252 费用归属维度: 明细行内「费用类型」列) */
    public static final String CTRL_KEY_LINES = "lines";
    public static final String CTRL_KEY_ROWS = "rows";
    /** 明细行「发生时间」子键 (V252 固化 date 列) 与顶层「费用归属月」控件实例键 (V382 text#2) */
    public static final String CTRL_KEY_OCCURRED = "date";
    public static final String CTRL_KEY_PERIOD = "text#2";

    private ReimConstants() {
    }
}
