package com.jc.oa.demand.notify;

/**
 * 需求管理通知词面单点 (模板 key / 变量名 / 变量标签与示例)。
 *
 * <p>正文在库 (sys_msg_template, V274), 契约在 DemandNotifyTemplateSource —— 八枚模板变量集合
 * 必须与 V274 variables 逐字相同 ({code,title,submitter,handler,reason,commenter} 子集);
 * demandId 只喂路由 jump_url 渲染 ({@code /demand/{demandId}}), 不入正文契约。</p>
 */
public final class DemandNotifyConstants {

    /** 新需求 (提交/代录 → 受理人) */
    public static final String TPL_SUBMITTED = "demand_submitted";
    /** 已受理 (0→1 → 提交人) */
    public static final String TPL_ACCEPTED = "demand_accepted";
    /** 已驳回 (0→4 → 提交人) */
    public static final String TPL_REJECTED = "demand_rejected";
    /** 待验收 (1→2 → 提交人) */
    public static final String TPL_FINISHED = "demand_finished";
    /** 已验收 (2→3 验收/强制完成 → 提交人) */
    public static final String TPL_VERIFIED = "demand_verified";
    /** 被退回 (2→1 → 受理人) */
    public static final String TPL_RETURNED = "demand_returned";
    /** 已改派 (0 期改派 → 新受理人) */
    public static final String TPL_REASSIGNED = "demand_reassigned";
    /** 新留言 (→ 对方) */
    public static final String TPL_COMMENTED = "demand_commented";

    /** 变量: 单号 / 标题 / 提交人 / 受理人 / 理由 / 留言人 */
    public static final String VAR_CODE = "code";
    public static final String VAR_TITLE = "title";
    public static final String VAR_SUBMITTER = "submitter";
    public static final String VAR_HANDLER = "handler";
    public static final String VAR_REASON = "reason";
    public static final String VAR_COMMENTER = "commenter";
    /** 额外键 (不入正文契约): 需求 id 只喂 jump_url → /demand/{demandId} */
    public static final String VAR_DEMAND_ID = "demandId";

    public static final String LABEL_CODE = "需求单号";
    public static final String LABEL_TITLE = "需求标题";
    public static final String LABEL_SUBMITTER = "提交人";
    public static final String LABEL_HANDLER = "受理人";
    public static final String LABEL_REASON = "理由";
    public static final String LABEL_COMMENTER = "留言人";

    public static final String SAMPLE_CODE = "XQ-20261119-001";
    public static final String SAMPLE_TITLE = "补齐客户对账导出";
    public static final String SAMPLE_SUBMITTER = "张三";
    public static final String SAMPLE_HANDLER = "李四";
    public static final String SAMPLE_REASON = "口径调整, 重新处理";
    public static final String SAMPLE_COMMENTER = "王五";

    private DemandNotifyConstants() {
    }
}