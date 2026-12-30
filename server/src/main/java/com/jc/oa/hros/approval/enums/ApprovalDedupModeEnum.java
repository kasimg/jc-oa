package com.jc.oa.hros.approval.enums;

/**
 * 审批人去重方式 (V158 hros_approval_route.dedup_mode), 对齐企微「审批人重复」语义:
 * 同一审批人在节点链出现多次时——
 * 1 全部保留 (不去重, 每次都要审) / 2 自动通过重复 (首个节点照常审, 后续重复节点自动同意随签)
 * / 3 自动跳过重复 (物化时直接剔除后续重复节点, 链上不留行)。
 */
public enum ApprovalDedupModeEnum implements ApprovalCodedEnum {

    KEEP_ALL(1, "全部保留"),
    AUTO_PASS(2, "自动通过重复"),
    SKIP(3, "自动跳过重复");

    private final int code;
    private final String text;

    ApprovalDedupModeEnum(int code, String text) {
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

    /** 可空语义方法 (红线 10「查无」口径): null = 非码值 */
    public static ApprovalDedupModeEnum ofCode(Integer code) {
        return ApprovalCodedEnum.ofCode(ApprovalDedupModeEnum.class, code);
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        return ApprovalCodedEnum.textOf(ApprovalDedupModeEnum.class, code);
    }
}
