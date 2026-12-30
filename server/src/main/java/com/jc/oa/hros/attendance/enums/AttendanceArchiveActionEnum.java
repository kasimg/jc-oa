package com.jc.oa.hros.attendance.enums;

/**
 * 月报管理动作 (hros_att_monthly_adjust_log.action, V202 工资考勤全链刀② G8):
 * 1 人事封账 / 2 财务审批通过落档 / 3 解封 / 4 人事改判 (改月报计数列并留痕)。
 * V292 起: 1 = 整组封账每人留痕 (在册口径成员各一行); 2/3 为历史留痕口径 (财务落档与行级解封下线);
 * 4 人事改判保留。常量名带 ARCHIVE_ 前缀避让全域枚举短名对账。
 */
public enum AttendanceArchiveActionEnum {

    ARCHIVE_SEAL(1, "人事封账"),
    ARCHIVE_FINANCE(2, "财务落档"),
    ARCHIVE_UNSEAL(3, "解封"),
    ARCHIVE_ADJUST(4, "人事改判");

    private final int code;
    private final String text;

    AttendanceArchiveActionEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        if (code == null) {
            return "";
        }
        for (AttendanceArchiveActionEnum value : values()) {
            if (value.code == code) {
                return value.text;
            }
        }
        return "";
    }
}
