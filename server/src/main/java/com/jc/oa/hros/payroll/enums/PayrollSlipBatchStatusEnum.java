package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 工资条发放批状态值域枚举 (V157 hros_sal_slip_batch.status):
 * 1 未发送 (建批后行对门户不可见) → 2 已发送 (逐员工站内信, 行开放自助确认/异议)。
 */
public enum PayrollSlipBatchStatusEnum {

    DRAFT(1, "未发送"),
    SENT(2, "已发送");

    private final int code;
    private final String text;

    PayrollSlipBatchStatusEnum(int code, String text) {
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
    public static PayrollSlipBatchStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollSlipBatchStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        PayrollSlipBatchStatusEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
