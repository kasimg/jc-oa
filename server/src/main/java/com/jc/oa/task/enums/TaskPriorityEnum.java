package com.jc.oa.task.enums;

import com.jc.oa.common.base.OaConstants;

/**
 * 任务紧急程度 (task_main.priority, V188): 1 普通 / 2 重要 / 3 紧急。
 *
 * <p>只参与<b>行色与排序</b>, 不参与提醒时间计算 —— 用户 2026-10-30 明确「提醒规则自己配,
 * 紧急程度只上色」, 前面一版「紧急自动加提醒提前量」已裁掉 (规则可见、可改, 不做隐式魔法)。</p>
 */
public enum TaskPriorityEnum {

    NORMAL(1, "普通"),
    IMPORTANT(2, "重要"),
    URGENT(3, "紧急");

    private final int code;
    private final String text;

    TaskPriorityEnum(int code, String text) {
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
    public static TaskPriorityEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (TaskPriorityEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 */
    public static String textOf(Integer code) {
        TaskPriorityEnum value = ofCode(code);
        return value == null ? OaConstants.EMPTY : value.text;
    }
}
