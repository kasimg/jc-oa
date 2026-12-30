package com.jc.oa.hros.personnel.enums;

/** 自定义字段控件类型 (原站探测证实 1/3/4/5 可建; 2 数字与 7 长文本为沙箱同族补齐)。 */
public enum CustomFieldTypeEnum {

    TEXT(1, "文本"),
    NUMBER(2, "数字"),
    DATE(3, "日期"),
    SINGLE(4, "单选"),
    MULTIPLE(5, "多选"),
    LONG_TEXT(7, "长文本");

    private final int code;
    private final String text;

    CustomFieldTypeEnum(int code, String text) {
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
        for (CustomFieldTypeEnum value : values()) {
            if (value.code == code) {
                return true;
            }
        }
        return false;
    }
}
