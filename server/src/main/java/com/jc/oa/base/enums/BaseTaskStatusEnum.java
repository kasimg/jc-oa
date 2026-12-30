package com.jc.oa.base.enums;

/**
 * 基地任务状态 (base_task.status)。三态: 进行中 → 已完成 / 已终止;
 * 终态停填日报、停算固定绩效, 已产生的量与结算照算入账 (人手点, 不自动判定)。
 */
public enum BaseTaskStatusEnum {

    RUNNING(1, "进行中"),
    DONE(2, "已完成"),
    TERMINATED(3, "已终止");

    private final int code;
    private final String text;

    BaseTaskStatusEnum(int code, String text) {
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
    public static BaseTaskStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (BaseTaskStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        BaseTaskStatusEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
