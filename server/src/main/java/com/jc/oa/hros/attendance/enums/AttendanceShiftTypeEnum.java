package com.jc.oa.hros.attendance.enums;

/**
 * 班次类型 (V144 hros_att_shift.shift_type): 1=工作班 / 2=休息班。
 * 休息班为内置「休息」行 (排班日不出勤语义), 日结引擎遇休息班清行;
 * 写侧值域闸单点在本枚举 (对齐 AttendancePunchTypeEnum 形)。
 */
public enum AttendanceShiftTypeEnum {

    WORK(1, "工作班"),
    REST(2, "休息班");

    private final int code;
    private final String text;

    AttendanceShiftTypeEnum(int code, String text) {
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
    public static AttendanceShiftTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendanceShiftTypeEnum t : values()) {
            if (t.code == code) {
                return t;
            }
        }
        return null;
    }

    /** 码值文案 (越界空串, 读侧映射口径) */
    public static String textOf(Integer code) {
        AttendanceShiftTypeEnum t = ofCode(code);
        return t == null ? "" : t.text;
    }
}
