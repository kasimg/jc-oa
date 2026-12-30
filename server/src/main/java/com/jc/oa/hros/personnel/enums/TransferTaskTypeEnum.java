package com.jc.oa.hros.personnel.enums;

/**
 * 异动单类型枚举码 (spec 样本023 全集 {1调岗/2晋升/3降级/4离职/6转正/7调薪/8转全职} 的第一刀
 * 子集 —— 离职/转正已有专单专接口, 调薪/转全职工资域未立, 只留任职信息变更三型)。
 */
public enum TransferTaskTypeEnum {

    // REASSIGN 而非 TRANSFER: 常量短名避开 AssetKindEnum.TRANSFER(3, 调拨) 全域对账歧义
    REASSIGN(1, "调岗"),
    PROMOTE(2, "晋升"),
    DEMOTE(3, "降级");

    private final int code;
    private final String text;

    TransferTaskTypeEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static boolean valid(Integer code) {
        if (code == null) {
            return false;
        }
        for (TransferTaskTypeEnum value : values()) {
            if (value.code == code) {
                return true;
            }
        }
        return false;
    }

    public static String textOf(Integer code) {
        if (code == null) {
            return "";
        }
        for (TransferTaskTypeEnum value : values()) {
            if (value.code == code) {
                return value.text;
            }
        }
        return "";
    }
}
