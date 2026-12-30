package com.jc.oa.task.notify;

/**
 * 任务中心通知词面单点 (模板 key / 变量名 / 变量标签与示例)。
 * 正文在库 (sys_msg_template, V189), 契约在 TaskNotifyTemplateSource —— 变量集合必须与
 * V189 六模板的 variables 逐字相同 (标题+正文占位符集合 = 声明集合)。
 */
public final class TaskNotifyConstants {

    /** 新任务 (下发 → 目标人; site + push) */
    public static final String TPL_DISPATCH = "task_dispatch";
    /** 临期 (截止前规则命中 → 目标人; site + push) */
    public static final String TPL_DUE_SOON = "task_due_soon";
    /** 逾期催办 (截止后规则命中 → 目标人; site + push) */
    public static final String TPL_OVERDUE = "task_overdue";
    /** 完成 (目标人完成 → 发起人; 仅 site) */
    public static final String TPL_DONE = "task_done";
    /** 改期 (发起人改期望完成时间 → 目标人; 仅 site) */
    public static final String TPL_RESCHEDULE = "task_reschedule";
    /** 撤回 (发起人撤回 → 目标人; 仅 site) */
    public static final String TPL_RETRACT = "task_retract";

    /** 变量: 发起人显示名 */
    public static final String VAR_INITIATOR_NAME = "initiatorName";
    /** 变量: 任务标题 */
    public static final String VAR_TASK_TITLE = "taskTitle";
    /** 变量: 期望完成时间文案 (未设置 = TaskConstants.DUE_NONE) */
    public static final String VAR_DUE_TEXT = "dueText";
    /** 变量: 完成人显示名 */
    public static final String VAR_ASSIGNEE_NAME = "assigneeName";
    /** 变量: 完成备注段 (无备注 = 空串, 含前导标点) */
    public static final String VAR_NOTE = "note";
    /** 变量: 撤回原因段 (未填 = 空串, 含前导标点) */
    public static final String VAR_REASON = "reason";
    /**
     * 额外键 (不入正文契约): 任务 id 只喂 jump_url 渲染 → /tasks?focus={taskId}。
     * 正文里没有任务编号可写, 故它不能出现在 title/content 里 (否则契约校验判缺占位)。
     */
    public static final String VAR_TASK_ID = "taskId";

    public static final String LABEL_INITIATOR_NAME = "发起人";
    public static final String LABEL_TASK_TITLE = "任务标题";
    public static final String LABEL_DUE_TEXT = "期望完成时间";
    public static final String LABEL_ASSIGNEE_NAME = "完成人";
    public static final String LABEL_NOTE = "完成备注";
    public static final String LABEL_REASON = "撤回原因";

    public static final String SAMPLE_INITIATOR_NAME = "张三";
    public static final String SAMPLE_TASK_TITLE = "补齐客户拜访记录";
    public static final String SAMPLE_DUE_TEXT = "2026-11-02 18:00";
    public static final String SAMPLE_ASSIGNEE_NAME = "李四";
    public static final String SAMPLE_NOTE = "，备注：材料已归档";
    public static final String SAMPLE_REASON = "，原因：口径调整, 重新下发";

    private TaskNotifyConstants() {
    }
}
