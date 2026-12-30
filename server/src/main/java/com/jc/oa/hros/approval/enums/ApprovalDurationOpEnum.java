package com.jc.oa.hros.approval.enums;

/**
 * 路由时长算子 (V145 hros_approval_route.duration_op), 词面对齐企微条件分支:
 * 1大于 / 2大于等于 / 3等于 / 4小于 / 5小于等于 / 6介于 [下界, 上界]。
 * 判定单源 ApprovalDurationUtils.matches。
 */
public enum ApprovalDurationOpEnum implements ApprovalCodedEnum {

    GT(1, "大于"),
    GE(2, "大于等于"),
    EQ(3, "等于"),
    LT(4, "小于"),
    LE(5, "小于等于"),
    BETWEEN(6, "介于");

    private final int code;
    private final String text;

    ApprovalDurationOpEnum(int code, String text) {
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

    /** 码值解析 (越界 null, 调用方闸) */
    public static ApprovalDurationOpEnum ofCode(Integer code) {
        return ApprovalCodedEnum.ofCode(ApprovalDurationOpEnum.class, code);
    }
}
