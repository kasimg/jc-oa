package com.jc.oa.hros.personnel.enums;

/** 性别枚举码 (探测证实: 0=女 / 1=男 可建单, 2 等其余值原站直接 800015 拒, 本仓同闸 PER-1003)。 */
public enum SexEnum {

    FEMALE(0, "女"),
    MALE(1, "男");

    private final int code;
    private final String text;

    SexEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 枚举码闸 (null = 未传也算非法, 建档必填) */
    public static boolean valid(Integer code) {
        if (code == null) {
            return false;
        }
        for (SexEnum value : values()) {
            if (value.code == code) {
                return true;
            }
        }
        return false;
    }

    /** 码 → 文案 (非法码兜空串) */
    public static String textOf(Integer code) {
        if (code == null) {
            return "";
        }
        for (SexEnum value : values()) {
            if (value.code == code) {
                return value.text;
            }
        }
        return "";
    }
}
