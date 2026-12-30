package com.jc.oa.hros.personnel.enums;

/** 婚姻状况码 (原站 is_married 字段为字典控件, 具体码不可观测; 沙箱自定 0~3)。 */
public enum MaritalStatusEnum {

    SINGLE(0, "未婚"),
    MARRIED(1, "已婚"),
    DIVORCED(2, "离异"),
    WIDOWED(3, "丧偶");

    private final int code;
    private final String text;

    MaritalStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static MaritalStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (MaritalStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    public static String textOf(Integer code) {
        MaritalStatusEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
