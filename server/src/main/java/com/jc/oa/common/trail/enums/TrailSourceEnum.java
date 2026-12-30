package com.jc.oa.common.trail.enums;

/**
 * 留痕来源: 人工操作 vs 系统触发 (定时/OCR/跑批等)。来源与操作人一并保留, 系统来源 actor 名写系统标识。
 */
public enum TrailSourceEnum {

    USER("人工"),
    SYSTEM("系统");

    private final String text;

    TrailSourceEnum(String text) {
        this.text = text;
    }

    public String code() {
        return name();
    }

    public String text() {
        return text;
    }

    public static TrailSourceEnum of(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        for (TrailSourceEnum item : values()) {
            if (item.name().equalsIgnoreCase(value) || item.text.equals(value)) {
                return item;
            }
        }
        return null;
    }
}
