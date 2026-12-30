package com.jc.oa.hros.personnel.enums;

/** 离职类型枚举码 (V102 leave_type CHECK 1~6; 探测证实 1/3/6 可建单, 全集口径照 spec 样本023)。 */
public enum LeaveTypeEnum {

    VOLUNTARY(1, "主动离职"),
    EXPIRED(2, "合同到期"),
    TERMINATED(3, "辞退"),
    LAID_OFF(4, "裁员"),
    FIRED(5, "开除"),
    AUTO(6, "自动离职");

    private final int code;
    private final String text;

    LeaveTypeEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static boolean valid(Integer code) {
        if (code == null) {
            return false;
        }
        for (LeaveTypeEnum value : values()) {
            if (value.code == code) {
                return true;
            }
        }
        return false;
    }

    /** 被动离职五类 (2 到期 / 3 辞退 / 4 裁员 / 5 开除 / 6 自动; 人事发起入口专用, D30/D37) */
    public static boolean passiveValid(Integer code) {
        return code != null && code >= EXPIRED.code && code <= AUTO.code;
    }

    public static String textOf(Integer code) {
        if (code == null) {
            return "";
        }
        for (LeaveTypeEnum value : values()) {
            if (value.code == code) {
                return value.text;
            }
        }
        return "";
    }
}
