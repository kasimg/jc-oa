package com.jc.oa.hros.checkin.enums;

/**
 * 打卡类型 (hros_checkin_record.checkin_type): 1 上班 / 2 下班。
 * 只作出勤方向留痕, 不与考勤班次时段联动 (本刀不接考勤引擎)。
 */
public enum CheckinTypeEnum {

    ON_DUTY(1, "上班"),
    OFF_DUTY(2, "下班");

    private final int code;
    private final String text;

    CheckinTypeEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 枚举 (null/越界 → null, 调用方折 TYPE_INVALID) */
    public static CheckinTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (CheckinTypeEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (越界空串, 读侧映射口径) */
    public static String textOf(Integer code) {
        CheckinTypeEnum value = ofCode(code);
        return value == null ? "" : value.text;
    }
}
