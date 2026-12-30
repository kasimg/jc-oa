package com.jc.oa.base;

/**
 * 基地域通知常量 (V238 定案 20④: 点结站内信)。模板正文在库 (V238), 代码存契约;
 * 受众 RECEIVERS (收件人 = 当月在册成员绑定账号, 事件方现算, 不走角色/权限点解析)。
 */
public final class BaseNotifyConstants {

    /** 模板 key: 任务量点结 (sys_msg_template.msg_type) */
    public static final String TPL_SETTLE = "base_settle";

    public static final String VAR_TASK_TITLE = "taskTitle";
    public static final String VAR_YM = "ym";
    public static final String VAR_TOTAL_QTY = "totalQty";
    public static final String VAR_OVER_QTY = "overQty";
    public static final String VAR_TASK_ID = "taskId";

    public static final String LABEL_TASK_TITLE = "任务标题";
    public static final String LABEL_YM = "结算月份";
    public static final String LABEL_TOTAL_QTY = "当月合计";
    public static final String LABEL_OVER_QTY = "当月超量";
    public static final String LABEL_TASK_ID = "任务编号";

    public static final String SAMPLE_TASK_TITLE = "XX基地·清扫(件)";
    public static final String SAMPLE_YM = "2026-11";
    public static final String SAMPLE_TOTAL_QTY = "1280";
    public static final String SAMPLE_OVER_QTY = "360";

    private BaseNotifyConstants() {
    }
}
