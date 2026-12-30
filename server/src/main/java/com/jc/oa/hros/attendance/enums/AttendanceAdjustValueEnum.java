package com.jc.oa.hros.attendance.enums;

/**
 * 日级调整值域 (hros_att_daily_adjust.adjust_value, 刀 E 设计定案 21③)。
 * 首期四档: 出差/外出/免计正常/缺勤 —— 请假类**永不进值域** (涉假期余额变动一律走审批
 * 流程, 余额账不经 adjust, 红线); 后续放开请假类须联动扣减余额且拒绝透支。
 * 日结落点 (引擎重算最高优先输入的映射): 出差/外出/免计正常 → 正常 (判罚收口, 迟到早退
 * 分钟清零, 与公差日按出勤收口同语义); 缺勤 → 旷工。整天请假冲抵日 (status=请假) adjust
 * 不覆盖 —— 假账 (leave 分钟/折天口径列) 原样保留, adjust 只掰判罚不动假。
 */
public enum AttendanceAdjustValueEnum {

    TRIP(1, "出差"),
    OUTING(2, "外出"),
    EXEMPT_NORMAL(3, "免计正常"),
    ABSENT(4, "缺勤");

    private final int code;
    private final String text;

    AttendanceAdjustValueEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 调整值 → 日结状态落点 (AttendanceDailyStatusEnum 码; 出差/外出/免计=正常, 缺勤=旷工) */
    public int mappedDailyStatus() {
        return this == ABSENT
                ? AttendanceDailyStatusEnum.ABSENT.code()
                : AttendanceDailyStatusEnum.NORMAL.code();
    }

    /** 码 → 枚举 (可空语义: null / 未登记码 → null; 请假类等未登记码在此折 null, 由值域闸拒) */
    public static AttendanceAdjustValueEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendanceAdjustValueEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        AttendanceAdjustValueEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
