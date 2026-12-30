package com.jc.oa.hros.checkin.enums;

/**
 * 打卡判定结论 (hros_checkin_record.result): 1 通过 / 2 可疑 / 3 拒绝。
 * 优先级: 任一拒绝 → 拒绝; 否则任一可疑 → 可疑; 否则通过。
 */
public enum CheckinResultEnum {

    PASS(1, "通过"),
    SUSPICIOUS(2, "可疑"),
    REJECT(3, "拒绝");

    private final int code;
    private final String text;

    CheckinResultEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 文案 (越界空串) */
    public static String textOf(Integer code) {
        if (code == null) {
            return "";
        }
        for (CheckinResultEnum value : values()) {
            if (value.code == code) {
                return value.text;
            }
        }
        return "";
    }
}
