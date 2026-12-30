package com.jc.oa.hros.attendance.enums;

/**
 * 组级特殊日期类型 (V144 hros_att_group_special_day.day_type):
 * 1=无需打卡 (当日按休处理) / 2=需打卡 (调休上班语义)。
 * 判定优先级单源在 AttendanceCalendarService: 特殊日期 &gt; 全局节假日 &gt; 工作日位图。
 */
public enum AttendanceSpecialDayTypeEnum {

    OFF(1, "无需打卡"),
    WORK(2, "需打卡");

    private final int code;
    private final String text;

    AttendanceSpecialDayTypeEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码值解析 (越界 null, 调用方闸) */
    public static AttendanceSpecialDayTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendanceSpecialDayTypeEnum t : values()) {
            if (t.code == code) {
                return t;
            }
        }
        return null;
    }

    /** 码值文案 (越界空串, 读侧映射口径) */
    public static String textOf(Integer code) {
        AttendanceSpecialDayTypeEnum t = ofCode(code);
        return t == null ? "" : t.text;
    }
}
