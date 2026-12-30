package com.jc.oa.hros.approval.enums;

/**
 * 请假单半日档 (hros_approval_form.start_slot / end_slot, V117)。
 * 〔自研定案, 形态参照 recon/specs/attendance.md §2.8: 原站请假按时段粒度勾选, 本仓自研
 * 「day 日期 + slot 半日枚举」〕: 起止各挂一档, 两列皆 null = 全天 (兼容旧整天载荷)。
 * 覆盖语义 (余额已用/日结冲抵单源): start_slot=PM → 起始日仅下午 = 半天;
 * end_slot=AM → 结束日仅上午 = 半天。
 */
public enum ApprovalLeaveSlotEnum implements ApprovalCodedEnum {

    AM(1, "上午"),
    PM(2, "下午");

    private final int code;
    private final String text;

    ApprovalLeaveSlotEnum(int code, String text) {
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

    /** 码 → 枚举 (可空语义: null / 未登记码 → null, 调用方折 APR-1071) */
    public static ApprovalLeaveSlotEnum ofCode(Integer code) {
        return ApprovalCodedEnum.ofCode(ApprovalLeaveSlotEnum.class, code);
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        return ApprovalCodedEnum.textOf(ApprovalLeaveSlotEnum.class, code);
    }
}
