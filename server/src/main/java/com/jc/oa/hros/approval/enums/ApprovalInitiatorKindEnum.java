package com.jc.oa.hros.approval.enums;

/**
 * 发起人条件三型 (刀2 发起范围重构): 条件维 initiator 的 kind 载荷, 值集复用
 * conditions[].values (部门 id / 标签 id / sys_user id), 多值 OR 命中任一即中。
 * 1 部门含下级 (申请人部门祖先链与值集相交, 与 dept 维同口径) /
 * 2 标签 (申请人标签集与值集相交, 与 empTag 维同口径) / 3 成员 (值集含发起人 id)。
 */
public enum ApprovalInitiatorKindEnum implements ApprovalCodedEnum {

    DEPT(1, "部门(含下级)"),
    TAG(2, "标签"),
    MEMBERS(3, "指定成员");

    private final int code;
    private final String text;

    ApprovalInitiatorKindEnum(int code, String text) {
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
    public static ApprovalInitiatorKindEnum ofCode(Integer code) {
        return ApprovalCodedEnum.ofCode(ApprovalInitiatorKindEnum.class, code);
    }
}
