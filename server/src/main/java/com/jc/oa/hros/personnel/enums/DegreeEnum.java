package com.jc.oa.hros.personnel.enums;

/** 学位类型码 (沙箱自定; 原站 ov_degree 字典码不可观测)。 */
public enum DegreeEnum {

    NONE(0, "无"),
    BACHELOR(1, "学士"),
    MASTER(2, "硕士"),
    DOCTOR(3, "博士");

    private final int code;
    private final String text;

    DegreeEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static DegreeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (DegreeEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    public static String textOf(Integer code) {
        DegreeEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
