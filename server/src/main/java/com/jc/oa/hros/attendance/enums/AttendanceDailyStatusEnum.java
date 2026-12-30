package com.jc.oa.hros.attendance.enums;

/**
 * 日汇总状态 (hros_att_daily.status)。
 * 判定优先级 (单源 AttendanceStageUtils.evaluate, V218 自日结引擎抽取, 打卡模拟预演同源;
 * V222 G3 请假免卡段): 公差日按出勤收口 → NORMAL > 整天免卡假 (FULL) → LEAVE 冲抵 (迟到早退缺卡
 * 全零) > 半天假 (AM/PM) 另半天按卡判, 缺任一卡 → MISS_CARD (有半天假批着不判旷工) > 无任何卡
 * → ABSENT 旷工 > 单侧缺卡 → MISS_CARD > 迟到分钟 > 0 → LATE > 早退分钟 > 0 → EARLY > 其余 NORMAL。
 * 〔自研定案〕原站日历标记词面 (正常/迟到/早退/缺卡/旷工/请假/外出/出差/加班, bundle MarkBox
 * 取证) 一期只落前六档; 外出(公出)/加班标记与本刀「缺勤冲抵」无关, 后置登记 attendance.md 回填。
 */
public enum AttendanceDailyStatusEnum {

    NORMAL(1, "正常"),
    LATE(2, "迟到"),
    EARLY(3, "早退"),
    MISS_CARD(4, "缺卡"),
    ABSENT(5, "旷工"),
    LEAVE(6, "请假");

    private final int code;
    private final String text;

    AttendanceDailyStatusEnum(int code, String text) {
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
    public static AttendanceDailyStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendanceDailyStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        AttendanceDailyStatusEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
