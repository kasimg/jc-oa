package com.jc.oa.hros.approval.enums;

/**
 * 节点无人兜底方式 (V158 hros_approval_route.empty_node_mode):
 * 派生类来源 (dept_leader/dept_leader_chain) 解析不出人时——
 * 1 拒绝发起 (默认, 现状口径: 走错人比发不出去更糟) / 2 跳过空节点 (链上顺延)。
 * 指定成员/标签来源空集同口径消费 (保存口已闸非空, 运行期空 = 成员全被删的脏数据)。
 */
public enum ApprovalEmptyNodeModeEnum implements ApprovalCodedEnum {

    REJECT(1, "拒绝发起"),
    SKIP_EMPTY(2, "跳过空节点");

    private final int code;
    private final String text;

    ApprovalEmptyNodeModeEnum(int code, String text) {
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
    public static ApprovalEmptyNodeModeEnum ofCode(Integer code) {
        return ApprovalCodedEnum.ofCode(ApprovalEmptyNodeModeEnum.class, code);
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        return ApprovalCodedEnum.textOf(ApprovalEmptyNodeModeEnum.class, code);
    }
}
