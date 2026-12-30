package com.jc.oa.task.enums;

import com.jc.oa.common.base.OaConstants;

/**
 * 提醒规则相对截止时刻的位置 (task_reminder.position, V188): 1 截止前 / 2 截止后。
 *
 * <p>截止前 = 临期提醒 (模板 task_due_soon), 截止后 = 逾期催办 (模板 task_overdue);
 * 位置只决定 fire_at 的加减方向与用哪枚模板, 不改变任务状态 (逾期仍是不落库的现算态)。</p>
 */
public enum TaskReminderPositionEnum {

    BEFORE(1, "截止前"),
    AFTER(2, "截止后");

    private final int code;
    private final String text;

    TaskReminderPositionEnum(int code, String text) {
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
    public static TaskReminderPositionEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (TaskReminderPositionEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 */
    public static String textOf(Integer code) {
        TaskReminderPositionEnum value = ofCode(code);
        return value == null ? OaConstants.EMPTY : value.text;
    }
}
