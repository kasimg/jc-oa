package com.jc.oa.task.enums;

import com.jc.oa.common.base.OaConstants;

/**
 * 任务状态 (task_main.status, V188): 1 进行中 / 2 已完成 / 3 已撤回。
 *
 * <p>三持久态, 逾期与临期<b>不落库</b> (查询现算, 见 TaskMapping) —— 落库态一旦含时间推导态,
 * 就多一条「谁在什么时刻把它改成逾期」的写路径, 与「只加展示不加弹窗」口径冲突。
 * 转移: 发起→1; 目标人完成→2 (终态); 发起人撤回→3 (终态); 2/3 后一切动作拒 (TASK-1010)。</p>
 */
public enum TaskStatusEnum {

    RUNNING(1, "进行中"),
    DONE(2, "已完成"),
    RETRACTED(3, "已撤回");

    private final int code;
    private final String text;

    TaskStatusEnum(int code, String text) {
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
    public static TaskStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (TaskStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限值域, 脏码兜空串不炸列表) */
    public static String textOf(Integer code) {
        TaskStatusEnum value = ofCode(code);
        return value == null ? OaConstants.EMPTY : value.text;
    }
}
