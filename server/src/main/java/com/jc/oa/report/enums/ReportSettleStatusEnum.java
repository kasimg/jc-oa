package com.jc.oa.report.enums;

/**
 * 日报结算月状态 (report_settle_month.status): 0 未确认 / 1 已确认。
 * 确认后结果冻结 (再提交/重算不改), 要改先取消确认; 当月只预览不能确认。
 */
public enum ReportSettleStatusEnum {

    PENDING(0, "未确认"),
    CONFIRMED(1, "已确认");

    private final int code;
    private final String text;

    ReportSettleStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码值解析 (越界 null, 调用方闸) */
    public static ReportSettleStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (ReportSettleStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        ReportSettleStatusEnum value = ofCode(code);
        return value == null ? "" : value.text();
    }
}