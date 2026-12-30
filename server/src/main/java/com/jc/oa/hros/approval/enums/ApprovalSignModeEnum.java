package com.jc.oa.hros.approval.enums;

/**
 * 节点多人审批方式 (V145 hros_approval_step.sign_mode), 码位对齐企微:
 * 1=依次审批 (每人一行 seq 递增) / 2=或签 (同 seq 任一人同意即过, 其余随签留痕)
 * / 3=会签 (同 seq 须全员同意)。
 */
public enum ApprovalSignModeEnum implements ApprovalCodedEnum {

    SEQUENCE(1, "依次审批"),
    ANY(2, "或签"),
    ALL(3, "会签");

    private final int code;
    private final String text;

    ApprovalSignModeEnum(int code, String text) {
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
    public static ApprovalSignModeEnum ofCode(Integer code) {
        return ApprovalCodedEnum.ofCode(ApprovalSignModeEnum.class, code);
    }
}
