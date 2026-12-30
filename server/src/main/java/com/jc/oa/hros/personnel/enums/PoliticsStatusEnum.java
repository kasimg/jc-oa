package com.jc.oa.hros.personnel.enums;

/** 政治面貌码 (沙箱自定; 原站 politics_status 字典码不可观测)。 */
public enum PoliticsStatusEnum {

    MASSES(1, "群众"),
    LEAGUE_MEMBER(2, "共青团员"),
    PARTY_MEMBER(3, "中共党员"),
    OTHER_PARTY(4, "民主党派"),
    OTHER(5, "其他");

    private final int code;
    private final String text;

    PoliticsStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static PoliticsStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PoliticsStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    public static String textOf(Integer code) {
        PoliticsStatusEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
