package com.jc.oa.hros.attendance.enums;

/**
 * 月度考勤确认状态 (hros_att_monthly.confirm_status, V117)。
 * 〔自研定案: 原站 attendance_confirm 独立单据域 (§2.9 generate/send/evidence/revoke 族) 后置,
 * 本刀只做「员工×自然月一行」的确认状态列 —— V292 起确认不再锁重算 (重算命中回未确认),
 * 封账前置要求未封账月的在职成员全已确认; 取消确认限管理端。
 * 0=未确认 (初始/已取消) / 1=已确认。
 */
public enum AttendanceConfirmStatusEnum {

    UNCONFIRMED(0, "未确认"),
    CONFIRMED(1, "已确认");

    private final int code;
    private final String text;

    AttendanceConfirmStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 枚举 (可空语义: null / 未登记码 → null) */
    public static AttendanceConfirmStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendanceConfirmStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        AttendanceConfirmStatusEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
