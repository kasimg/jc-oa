package com.jc.oa.hros.attendance.enums;

/**
 * 假期类型 (V146 hros_leave_type.code; 词面 V149 对齐原站两源证据 —— bundle holiday_type
 * 枚举 + vacation_type_list 实捕: 1事假/2病假(V282 改; V149 原站词面「短期病假」)/3婚假/
 * 4丧假/5年假/6调休假/7产假/8陪产假/9路途假/10探亲假/11看护假/12非出勤假/13产检假/14哺乳假;
 * V113 临时码位已随 V146 换轨)。
 * 字典行走表 (has_balance/unit/enable 管理端可调), 本枚举只是码值词面快照 —— 词面以表为准
 * 的读口直接 join hros_leave_type, 枚举只作无表时的兜底词面。
 * has_balance 的额度假种 (5年假/6调休) 才参与余额/流水/清零 (V146 定案)。
 */
public enum AttendanceLeaveTypeEnum {

    PERSONAL(1, "事假", "事假", false),
    SICK_SHORT(2, "病假", "病假", false),
    MARRIAGE(3, "婚假", "婚假", false),
    BEREAVEMENT(4, "丧假", "丧假", false),
    ANNUAL(5, "年假", "年假", true),
    COMPENSATORY(6, "调休假", "调休", true),
    MATERNITY(7, "产假", "产假", false),
    PATERNITY(8, "陪产假", "陪产", false),
    JOURNEY(9, "路途假", "路途", false),
    HOME_LEAVE(10, "探亲假", "探亲", false),
    CARE_LEAVE(11, "看护假", "看护", false),
    NON_ATTEND(12, "非出勤假", "非勤", false),
    PRENATAL(13, "产检假", "产检", false),
    NURSING(14, "哺乳假", "哺乳", false);

    private final int code;
    private final String text;
    /** 月报网格日格两字简称 (单元格放得下、互不混淆; 假种全称在备注列) */
    private final String gridText;
    /** 是否额度假种 (有余额/流水/清零语义; 对齐种子 has_balance) */
    private final boolean balanceTracked;

    AttendanceLeaveTypeEnum(int code, String text, String gridText, boolean balanceTracked) {
        this.code = code;
        this.text = text;
        this.gridText = gridText;
        this.balanceTracked = balanceTracked;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public String gridText() {
        return gridText;
    }

    public boolean balanceTracked() {
        return balanceTracked;
    }

    /** 码值解析 (越界 null, 调用方闸) */
    public static AttendanceLeaveTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttendanceLeaveTypeEnum t : values()) {
            if (t.code == code) {
                return t;
            }
        }
        return null;
    }

    /** 码值文案 (表字典缺席时的兜底词面) */
    public static String textOf(Integer code) {
        AttendanceLeaveTypeEnum t = ofCode(code);
        return t == null ? "" : t.text;
    }
}
