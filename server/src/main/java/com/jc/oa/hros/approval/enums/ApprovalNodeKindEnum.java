package com.jc.oa.hros.approval.enums;

/**
 * 节点种类 (V145 hros_approval_step.node_kind): 1=审批 / 2=抄送留痕。
 * 抄送行物化入链 (详情轨迹可见) 但不参与动作, 推进时跨过并通知其成员。
 */
public enum ApprovalNodeKindEnum implements ApprovalCodedEnum {

    APPROVER(1, "审批"),
    CC(2, "抄送");

    private final int code;
    private final String text;

    ApprovalNodeKindEnum(int code, String text) {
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
    public static ApprovalNodeKindEnum ofCode(Integer code) {
        return ApprovalCodedEnum.ofCode(ApprovalNodeKindEnum.class, code);
    }
}
