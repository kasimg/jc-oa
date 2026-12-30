package com.jc.oa.hros.attendance.enums;

/**
 * 打卡类型 (hros_att_punch.punch_type)。
 * 口径〔自研定案〕: 卡类型只作流水留痕与「缺卡」判定锚点 —— 迟到分钟取当日最早
 * 上班卡、早退分钟取当日最晚下班卡; 首末卡展示位则不限类型取当日最早/最晚
 * (原站多段卡/自由卡序逻辑属复杂班次族, 一期不做, 登记 attendance.md 回填)。
 */
public enum AttendancePunchTypeEnum {

    ON_DUTY(1, "上班"),
    OFF_DUTY(2, "下班");

    private final int code;
    private final String text;

    AttendancePunchTypeEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 枚举 (可空语义: null / 未登记码 → null, 调用方折 PUNCH_TYPE_INVALID) */
    public static AttendancePunchTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendancePunchTypeEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        AttendancePunchTypeEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
