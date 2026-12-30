package com.jc.oa.hros.approval.enums;

/**
 * 审批单据状态机 (hros_approval_form.status)。
 * 码值对齐原站 submit.status (1审批中/2已通过/3已驳回/4已撤销), 原站扩展态
 * 6通过后撤销/7已删除/10已支付 一期不做 (差异登记 approval.md 回填);
 * 原站无草稿态先例口径未知, 本仓裁掉草稿态 —— 提交即 1 (自研定案)。
 * 转移: 提交→1; 全链同意→2; 任一节点驳回→3 (终局, 不做退回修改; 驳回单可另起重提);
 * 发起人未审前撤销→4; 2/3/4 终局后一切动作拒 (APR-1032)。
 */
public enum ApprovalStatusEnum implements ApprovalCodedEnum {

    RUNNING(1, "审批中"),
    APPROVED(2, "已通过"),
    REJECTED(3, "已驳回"),
    CANCELLED(4, "已撤销");

    private final int code;
    private final String text;

    ApprovalStatusEnum(int code, String text) {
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

    /** 码 → 枚举 (可空语义: null / 未登记码 → null) */
    public static ApprovalStatusEnum ofCode(Integer code) {
        return ApprovalCodedEnum.ofCode(ApprovalStatusEnum.class, code);
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        return ApprovalCodedEnum.textOf(ApprovalStatusEnum.class, code);
    }
}
