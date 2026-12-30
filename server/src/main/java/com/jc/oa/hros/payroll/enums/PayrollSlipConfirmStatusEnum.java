package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 工资条自助确认状态值域枚举 (V157 hros_sal_slip_row.confirm_status):
 * 0 未确认 → 1 已确认 / 2 有异议; 1 仍可转 2 (确认后又发现异议), 2 不可回退
 * (HR 标记已处理不改状态, 只落 feedback_handled)。
 */
public enum PayrollSlipConfirmStatusEnum {

    UNCONFIRMED(0, "未确认"),
    CONFIRMED(1, "已确认"),
    DISPUTED(2, "有异议");

    private final int code;
    private final String text;

    PayrollSlipConfirmStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 可空语义方法 (红线 10「查无」口径): null = 非码值 */
    public static PayrollSlipConfirmStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollSlipConfirmStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        PayrollSlipConfirmStatusEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
