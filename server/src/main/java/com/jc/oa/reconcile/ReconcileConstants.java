package com.jc.oa.reconcile;

/**
 * 对账域共享常量 (ticket 07 逐票结算开票差异核对与确认快照)。
 * 核对状态/异常处理进度词面与 constants/state-texts.json 的 reconcile.* 族逐字一致;
 * 权限点 reconcile.explain / reconcile.confirm 对应迁移 V360 的 act: 目录行。
 */
public final class ReconcileConstants {

    /** 读键: 逐票差异核对行集 (读端点壳/fieldAcl/ReadGate 共用) */
    public static final String KEY_DIFFS = "reconInvoiceDiffs";
    /** 读键: 跨月对账异常与待办中心 (列表/详情共用; ticket 10) */
    public static final String KEY_EXCEPTIONS = "reconcileExceptions";

    /** 权限点: 填写差异说明 / 重新核对 (商务与财务) */
    public static final String EXPLAIN_POINT = "reconcile.explain";
    /** 权限点: 财务最终确认差异 (仅财务/管理员) */
    public static final String CONFIRM_POINT = "reconcile.confirm";

    /** 核算规则版本 (随规则升级递增; 落入确认快照与计算依据) */
    public static final String RULE_VERSION = "RECON_DIFF_V1";

    /** 核对状态: 先开票尚无对应结算 */
    public static final String CHECK_PENDING_LINK = "待关联结算";
    /** 核对状态: 金额相符 */
    public static final String CHECK_MATCHED = "一致";
    /** 核对状态: 存在非零差额待处理/待确认 */
    public static final String CHECK_TO_CONFIRM = "待确认";
    /** 核对状态: 财务已接受当次差异 */
    public static final String CHECK_CONFIRMED = "已确认";

    /** 异常处理进度: 无异常事项 (初次相符不创建差异事项) */
    public static final String PROGRESS_NONE = "";
    /** 异常处理进度: 待关联结算列为待办 */
    public static final String PROGRESS_TODO = "待办";
    /** 异常处理进度: 首次发现非零差额 / 依据变更重核后回到待处理 */
    public static final String PROGRESS_PENDING = "待处理";
    /** 异常处理进度: 商务或财务补充差异说明 */
    public static final String PROGRESS_IN_PROGRESS = "处理中";
    /** 异常处理进度: 财务确认接受差异 */
    public static final String PROGRESS_CONFIRMED = "已确认";
    /** 异常处理进度: 原业务更正后差额消失, 异常已解决 */
    public static final String PROGRESS_RESOLVED = "已解决";

    /** 差额方向: 结算较高 (正数) */
    public static final String SIDE_SETTLEMENT_HIGHER = "结算较高";
    /** 差额方向: 开票较高 (负数) */
    public static final String SIDE_INVOICE_HIGHER = "开票较高";
    /** 差额方向: 一致 */
    public static final String SIDE_EVEN = "一致";

    /** 处理事件: 创建核对记录 */
    public static final String EVENT_CREATED = "CREATED";
    /** 处理事件: 重新核对 */
    public static final String EVENT_RECHECK = "RECHECK";
    /** 处理事件: 补充差异说明 */
    public static final String EVENT_EXPLAIN = "EXPLAIN";
    /** 处理事件: 财务确认 */
    public static final String EVENT_CONFIRM = "CONFIRM";

    /** 确认结论缺省值 */
    public static final String DEFAULT_CONCLUSION = "接受差异";

    /** 核对状态与进度组合展示分隔符 (时间线 fromStatus/toStatus) */
    public static final String PAIR_SEP = "/";

    /** 计算公式说明 (落入快照计算依据) */
    public static final String FORMULA = "结算开票差额 = 关联客户结算含税金额合计 − 发票价税合计";
    /** 比较口径说明 (落入快照计算依据) */
    public static final String COMPARE_RULE = "按已入账到分的金额比较，零容差（0.01 元也记录，分以下尾数不比较）";

    /** 重核原因/说明词 */
    public static final String REASON_BASIS_CHANGED = "核对依据变更，重新核对";
    public static final String REASON_RESOLVED = "原始业务更正后差额消失";
    public static final String REASON_UNLINKED = "失去结算关联";
    public static final String REASON_CREATED = "创建核对记录";

    /** 快照内单据字段标签 (与 TrailFieldRules 金额敏感键词根一致) */
    public static final String FIELD_INVOICE_AMOUNT = "invoiceAmount";
    public static final String FIELD_LINKED_AMOUNT = "linkedAmount";
    public static final String FIELD_DIFF_AMOUNT = "diffAmount";

    /** 发票方向: 销项 */
    public static final int DIRECTION_SALES = 1;

    /** 角色基线: 商务专员 (仅可查看/处理项目商务负责人名下的差异) */
    public static final String BASE_BUSINESS = "business";

    private ReconcileConstants() {
    }

    /** 处理事件类型展示词 (码未知原样返回) */
    public static String eventText(String code) {
        if (EVENT_CREATED.equals(code)) {
            return "创建核对记录";
        }
        if (EVENT_RECHECK.equals(code)) {
            return "重新核对";
        }
        if (EVENT_EXPLAIN.equals(code)) {
            return "补充差异说明";
        }
        if (EVENT_CONFIRM.equals(code)) {
            return "财务确认差异";
        }
        return code == null ? "" : code;
    }
}
