package com.jc.oa.task.enums;

import com.jc.oa.common.base.OaConstants;

/**
 * 提醒规则的偏移单位 (task_reminder.offset_unit, V188): 1 分钟 / 2 小时 / 3 天。
 * 偏移数量 1~9999 由 V188 CHECK 限定 (TaskConstants.OFFSET_MIN/MAX 同值)。
 */
public enum TaskReminderUnitEnum {

    MINUTE(1, "分钟"),
    HOUR(2, "小时"),
    DAY(3, "天");

    private final int code;
    private final String text;

    TaskReminderUnitEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 枚举 (null / 未登记码 → null) */
    public static TaskReminderUnitEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (TaskReminderUnitEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 */
    public static String textOf(Integer code) {
        TaskReminderUnitEnum value = ofCode(code);
        return value == null ? OaConstants.EMPTY : value.text;
    }
}
