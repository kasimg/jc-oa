package com.jc.oa.common.trail.enums;

/**
 * 关键字段敏感分类: 金额 / 时间归属 / 项目归属更正必须填写原因 (ticket 02)。
 * 读侧金额类在字段隐藏时同步脱敏, 避免从时间线/说明/快照泄露。
 */
public enum TrailSensitivityEnum {

    NONE("非关键"),
    AMOUNT("金额"),
    TIME_ATTRIBUTION("时间归属"),
    PROJECT_ATTRIBUTION("项目归属");

    private final String text;

    TrailSensitivityEnum(String text) {
        this.text = text;
    }

    public String code() {
        return name();
    }

    public String text() {
        return text;
    }

    public boolean sensitive() {
        return this != NONE;
    }
}
