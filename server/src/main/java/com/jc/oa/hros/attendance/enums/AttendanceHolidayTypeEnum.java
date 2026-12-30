package com.jc.oa.hros.attendance.enums;

/**
 * 全局节假日类型 (V144 hros_holiday.day_type): 1=休 (非工作日) / 2=班 (调休上班)。
 * 日结引擎统一引用; 演示种子只含休日, 班日由管理端维护 (V144 种子注释)。
 */
public enum AttendanceHolidayTypeEnum {

    OFF(1, "休"),
    WORK(2, "班");

    private final int code;
    private final String text;

    AttendanceHolidayTypeEnum(int code, String text) {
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
    public static AttendanceHolidayTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendanceHolidayTypeEnum t : values()) {
            if (t.code == code) {
                return t;
            }
        }
        return null;
    }

    /** 码值文案 (越界空串, 读侧映射口径) */
    public static String textOf(Integer code) {
        AttendanceHolidayTypeEnum t = ofCode(code);
        return t == null ? "" : t.text;
    }
}
