package com.jc.oa.base.enums;

/**
 * 基地档案状态 (base_info.status)。
 */
public enum BaseStatusEnum {

    ENABLED(1, "启用"),
    DISABLED(2, "停用");

    private final int code;
    private final String text;

    BaseStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 枚举 (可空语义: null / 未登记码 → null) */
    public static BaseStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (BaseStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 语义外未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        BaseStatusEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
