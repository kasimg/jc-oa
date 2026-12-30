package com.jc.oa.hros.approval.enums;

/**
 * 路由节点种类 (V145 nodes[].kind): approver=审批 / cc=抄送。
 */
public enum ApprovalRouteKindEnum implements ApprovalKeyedEnum {

    APPROVER("approver"),
    CC("cc");

    private final String key;

    ApprovalRouteKindEnum(String key) {
        this.key = key;
    }

    @Override
    public String key() {
        return key;
    }

    /** 键值解析 (越界 null, 调用方闸) */
    public static ApprovalRouteKindEnum ofKey(String key) {
        return ApprovalKeyedEnum.ofKey(ApprovalRouteKindEnum.class, key);
    }
}
