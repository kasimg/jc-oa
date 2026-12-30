package com.jc.oa.hros.personnel.enums;

/** 学历码 (探测证实 4=本科可写; 其余档位为沙箱同族补齐)。 */
public enum EducationEnum {

    PRIMARY_OR_BELOW(1, "初中及以下"),
    HIGH_SCHOOL(2, "高中/中专"),
    COLLEGE(3, "大专"),
    BACHELOR(4, "本科"),
    MASTER(5, "硕士"),
    DOCTOR(6, "博士"),
    OTHER(7, "其他");

    private final int code;
    private final String text;

    EducationEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static EducationEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (EducationEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    public static String textOf(Integer code) {
        EducationEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
