package com.jc.oa.hros.approval.notify;

/**
 * 审批通知: 模板 key / 变量名 / 变量界面标签与示例 (与 V190 迁移逐字对应)。
 *
 * <p>五个时机五枚模板 (发起·轮转 / 终局 / 抄送 / 催办 / 交接), 文案进 sys_msg_template
 * 可改; 直投时代的 title 拼装常量 (TEXT_TITLE_*) 随收编退役。</p>
 */
public final class ApprovalNotifyConstants {

    /** 发起·轮转 → 当前节点审批人 (V6 已播种子, V190 改为英文变量契约) */
    public static final String TPL_TODO = "approval_todo";
    /** 终局 (通过/驳回) → 发起人 */
    public static final String TPL_DONE = "approval_done";
    /** 跨节点抄送 → cc 行成员 */
    public static final String TPL_CC = "approval_cc";
    /** 催办 → 当前节点未处理审批人 */
    public static final String TPL_URGE = "approval_urge";
    /** 交接 → 接手人 */
    public static final String TPL_HANDOVER = "approval_handover";

    /** 变量名 (英文; 前端显示 LABEL_*) */
    public static final String VAR_FORM_TYPE = "formType";
    public static final String VAR_INITIATOR_NAME = "initiatorName";
    public static final String VAR_REASON = "reason";
    public static final String VAR_RESULT = "result";
    public static final String VAR_FROM_NAME = "fromName";
    public static final String VAR_COUNT = "count";

    /** 变量界面标签 */
    public static final String LABEL_FORM_TYPE = "审批类型";
    public static final String LABEL_INITIATOR_NAME = "发起人";
    public static final String LABEL_REASON = "事由";
    public static final String LABEL_RESULT = "审批结果";
    public static final String LABEL_FROM_NAME = "交接人";
    public static final String LABEL_COUNT = "在途单数";

    /** 变量示例 (前端编辑/预览用) */
    public static final String SAMPLE_FORM_TYPE = "请假";
    public static final String SAMPLE_INITIATOR_NAME = "张三";
    public static final String SAMPLE_REASON = "家中有事, 需请假两天";
    public static final String SAMPLE_RESULT = "已通过";
    public static final String SAMPLE_FROM_NAME = "李四";
    public static final String SAMPLE_COUNT = "3";

    private ApprovalNotifyConstants() {
    }
}
