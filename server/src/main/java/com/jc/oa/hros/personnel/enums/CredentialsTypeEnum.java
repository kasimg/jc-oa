package com.jc.oa.hros.personnel.enums;

/** 证件类型码 (探测证实 1=身份证; 其余为沙箱同族补齐, 字典文本照原站字段名)。 */
public enum CredentialsTypeEnum {

    ID_CARD(1, "身份证"),
    PASSPORT(2, "护照"),
    HK_MACAU(3, "港澳居民来往内地通行证"),
    TAIWAN(4, "台湾居民来往大陆通行证"),
    MILITARY(5, "军官证"),
    OTHER(6, "其他");

    private final int code;
    private final String text;

    CredentialsTypeEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static CredentialsTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (CredentialsTypeEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    public static String textOf(Integer code) {
        CredentialsTypeEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
