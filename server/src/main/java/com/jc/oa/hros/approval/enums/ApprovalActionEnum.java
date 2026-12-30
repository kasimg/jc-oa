package com.jc.oa.hros.approval.enums;

/**
 * 审批节点动作 (hros_approval_step.action; null = 未处理)。
 * 码值对齐原站 timeline op_type (2审批通过/3审批拒绝); 原站 0发起/1处理中/4转交/
 * 11已退回 等动作位一期不做 (顺序单签链没有转交/退回轨迹)。
 * 展示词「未处理」对应原站节点态 NONE (bundle 实证节点处理人状态枚举)。
 */
public enum ApprovalActionEnum implements ApprovalCodedEnum {

    AGREE(2, "已同意"),
    REFUSE(3, "已驳回");

    /** 未处理展示词 (action 列为 null 的展示形态, 不是 DB 码值) */
    public static final String PENDING_TEXT = "未处理";

    private final int code;
    private final String text;

    ApprovalActionEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String text() {
        return text;
    }

    /** 码 → 文案 (null = 未处理词, 专属词面不走 ApprovalCodedEnum 通用 textOf; 未登记码兜空串) */
    public static String textOf(Integer code) {
        if (code == null) {
            return PENDING_TEXT;
        }
        for (ApprovalActionEnum value : values()) {
            if (value.code == code) {
                return value.text;
            }
        }
        return "";
    }
}
