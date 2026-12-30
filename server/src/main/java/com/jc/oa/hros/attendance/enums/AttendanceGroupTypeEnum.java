package com.jc.oa.hros.attendance.enums;

/**
 * 考勤组类型 (V144 hros_att_group.attendance_type), 码位对齐原站:
 * 1=固定班 / 2=排班班 / 100=弹性 / 98=不打卡。
 * 引擎口径〔刀1 定案, 偏离备案 attendance.md〕: 1/2 全语义; 100/98 码位预留、
 * 引擎按固定班降级 (组仍须挂班次, UI 标注降级), 刀4 排班落地后 2 走排班矩阵。
 */
public enum AttendanceGroupTypeEnum {

    FIXED_SHIFT(1, "固定班制"),
    SCHEDULED(2, "排班班制"),
    FLEXIBLE(100, "弹性班制"),
    NO_CLOCK(98, "不打卡");

    private final int code;
    private final String text;

    AttendanceGroupTypeEnum(int code, String text) {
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
    public static AttendanceGroupTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendanceGroupTypeEnum t : values()) {
            if (t.code == code) {
                return t;
            }
        }
        return null;
    }

    /** 码值文案 (越界空串, 读侧映射口径) */
    public static String textOf(Integer code) {
        AttendanceGroupTypeEnum t = ofCode(code);
        return t == null ? "" : t.text;
    }
}
