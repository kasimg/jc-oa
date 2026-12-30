package com.jc.oa.settle;

/**
 * 项目月度对账台账读口常量 (reconcile ticket 08):
 * 读键 + 对账展示状态词 (词面单源 constants/state-texts.json reconcile.* 族) + 来源/核实标注码。
 */
public final class SettleReconcileConstants {

    /** 项目月度对账台账读键 (列表与下钻共用: 同一权限点/数据范围/字段脱敏) */
    public static final String KEY_LEDGER = "reconcileLedger";
    /** 开票主体 × 打款主体独立汇总读键 (ticket 06 残留补齐) */
    public static final String KEY_ENTITY_SUMMARY = "reconcileEntitySummary";
    /** 对账看板导出写点 (ticket 09): 与看板同筛选/同范围/同脱敏的 xlsx 导出 */
    public static final String EXPORT_POINT = "reconcile.export";
    /** 导出文件名 (与 Web downloadBlob 同名) */
    public static final String EXPORT_FILE_FMT = "对账看板_%s.xlsx";

    /** 客户结算状态词 (state-texts.json reconcile.settlement_state) */
    public static final String SETTLED = "已结算";
    public static final String UNSETTLED = "未结算";

    /** 历史事实核实状态词 (state-texts.json reconcile.verify_state) */
    public static final String VERIFIED = "已核实";
    public static final String PENDING_VERIFY = "待核实";

    /** 归属元数据来源: 业务发生时结算快照 / 当前项目主档回落 */
    public static final String META_SNAPSHOT = "SNAPSHOT";
    public static final String META_MASTER = "MASTER";

    /** 回款来源: 新到账记录单笔/批量, 或存量已回款应收补入 (无 receipt 行) */
    public static final String RECEIPT_SINGLE = "SINGLE";
    public static final String RECEIPT_BATCH = "BATCH";
    public static final String RECEIPT_LEGACY = "LEGACY";

    /** 存量已回款应收状态值 (fin_receivable.status: 0 整理中 1 已录入 2 已回款) */
    public static final int RECEIVABLE_PAID_STATUS = 2;

    /** 待核实项: 存量已回款应收缺到账记录 / 缺到账日 / 历史归属待核实 */
    public static final String VERIFY_START = "startOn";
    public static final String VERIFY_END = "endOn";
    public static final String VERIFY_OWNER = "owner";
    public static final String VERIFY_CUSTOMER = "customer";
    public static final String VERIFY_PROJECT = "project";
    public static final String VERIFY_INDUSTRY = "industry";
    public static final String VERIFY_TAGS = "tags";
    public static final String VERIFY_RECEIPT = "receipt";

    private SettleReconcileConstants() {
    }
}
