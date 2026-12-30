package com.jc.oa.common.trail.enums;

/**
 * 统一业务留痕四类记录 (ticket 02): 原始凭证及识别结果 / 字段变更 / 状态流转 / 对账确认快照。
 */
public enum TrailKindEnum {

    SOURCE_DOC("原始凭证及识别结果"),
    FIELD_CHANGE("字段变更"),
    STATUS_CHANGE("状态流转"),
    CONFIRM_SNAPSHOT("对账确认快照");

    private final String text;

    TrailKindEnum(String text) {
        this.text = text;
    }

    public String code() {
        return name();
    }

    public String text() {
        return text;
    }

    /** 码或中文文案 → 枚举; 未知返回 null */
    public static TrailKindEnum of(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        for (TrailKindEnum item : values()) {
            if (item.name().equalsIgnoreCase(value) || item.text.equals(value)) {
                return item;
            }
        }
        return null;
    }
}
