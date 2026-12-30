package com.jc.oa.hros.approval.enums;

/**
 * 路由审批节点审批方式 (V145 nodes[].mode): sequence=依次 / any=或签 / all=会签 /
 * single=单人 (刀①: 范围解析多人时由发起人选定一人; 存量三值节点一律显示「多人」)。
 * 与 ApprovalSignModeEnum 的 step 落列码 1/2/3 对应 (落列换码在 ChainService 单点)。
 */
public enum ApprovalNodeModeEnum implements ApprovalKeyedEnum {

    SEQUENCE("sequence", 1),
    ANY("any", 2),
    ALL("all", 3),
    /** 单人审批: 范围解析多人 = 发起人发起时选定一人 (物化前经 singleChoice 收窄) */
    SINGLE("single", 1);

    private final String key;
    private final int signModeCode;

    ApprovalNodeModeEnum(String key, int signModeCode) {
        this.key = key;
        this.signModeCode = signModeCode;
    }

    @Override
    public String key() {
        return key;
    }

    public int signModeCode() {
        return signModeCode;
    }

    /** 键值解析 (越界 null, 调用方闸) */
    public static ApprovalNodeModeEnum ofKey(String key) {
        return ApprovalKeyedEnum.ofKey(ApprovalNodeModeEnum.class, key);
    }
}
