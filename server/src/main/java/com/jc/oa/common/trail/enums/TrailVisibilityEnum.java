package com.jc.oa.common.trail.enums;

/**
 * 留痕可见范围: INTERNAL 仅内部权限内可见; SUPPLIER 额外向匹配供应商编号的供应商会话开放。
 * 供应商读取默认只认 SUPPLIER + 匹配 supplier_code + 执行侧单据, 未显式标 SUPPLIER 一律不发。
 */
public enum TrailVisibilityEnum {

    INTERNAL("内部"),
    SUPPLIER("供应商可见");

    private final String text;

    TrailVisibilityEnum(String text) {
        this.text = text;
    }

    public String code() {
        return name();
    }

    public String text() {
        return text;
    }

    public static TrailVisibilityEnum of(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        for (TrailVisibilityEnum item : values()) {
            if (item.name().equalsIgnoreCase(value) || item.text.equals(value)) {
                return item;
            }
        }
        return null;
    }
}
