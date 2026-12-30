package com.jc.oa.hros.attendance.enums;

/**
 * 假期余额变动类型 (V146 hros_leave_balance_log.change_type):
 * 1发放/2扣减/3调整/4清零/5加班转入/6销假回滚/7封账清零 (V201, 月报封账 C4 调休余额 → 加班补助 min)
 * /8授予覆写 (F-D8) /9到期清零 (V349 额度种到期自动清零, 不清零分界保留历史)。
 * 词面单源 (Mapping 只出文案)。
 */
public enum AttendanceBalanceChangeEnum {

    GRANT(1, "发放"),
    DEDUCT(2, "扣减"),
    ADJUST(3, "调整"),
    CLEAR(4, "清零"),
    OVERTIME_IN(5, "加班转入"),
    CANCEL_ROLLBACK(6, "销假回滚"),
    SEAL_CLEAR(7, "封账清零"),
    SAVE_MARK(8, "授予覆写"),
    EXPIRY_CLEAR(9, "到期清零");

    private final int code;
    private final String text;

    AttendanceBalanceChangeEnum(int code, String text) {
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
    public static AttendanceBalanceChangeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendanceBalanceChangeEnum c : values()) {
            if (c.code == code) {
                return c;
            }
        }
        return null;
    }

    /** 码值文案 (越界空串, 读侧映射口径) */
    public static String textOf(Integer code) {
        AttendanceBalanceChangeEnum c = ofCode(code);
        return c == null ? "" : c.text;
    }
}
