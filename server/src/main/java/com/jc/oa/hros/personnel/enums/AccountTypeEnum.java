package com.jc.oa.hros.personnel.enums;

/** 户口性质码 (沙箱自定; 原站 account_type 字典码不可观测)。 */
public enum AccountTypeEnum {

    URBAN(1, "城镇户口"),
    RURAL(2, "农村户口"),
    OTHER(3, "其他");

    private final int code;
    private final String text;

    AccountTypeEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static AccountTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AccountTypeEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    public static String textOf(Integer code) {
        AccountTypeEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
