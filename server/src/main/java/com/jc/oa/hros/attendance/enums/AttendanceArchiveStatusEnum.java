package com.jc.oa.hros.attendance.enums;

/**
 * 月报历史封账态 (hros_att_monthly.archive_status, V199 工资考勤全链刀② G8; v8 §6 三态)。
 * V292 方案 v2 第二刀起整列停用 (列保留历史留档, 业务零读零写): 封账态唯一载体改
 * hros_att_group_month (sealed), 财务落档与 attendance.monthly.finance 一并下线。
 * 本枚举仅保留历史枚举值供旧留痕 (hros_att_monthly_adjust_log action=2) 与跨域值对账测试引用。
 */
public enum AttendanceArchiveStatusEnum {

    DRAFT(1, "草稿"),
    SEALED(2, "封账待财务"),
    ARCHIVED(3, "已落档");

    private final int code;
    private final String text;

    AttendanceArchiveStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 枚举 (可空语义: null / 未登记码 → null; 存量行默认 1 由 DB DEFAULT 兜) */
    public static AttendanceArchiveStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendanceArchiveStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        AttendanceArchiveStatusEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
