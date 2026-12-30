package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 发放批状态机值域枚举 (V155 hros_sal_pay_batch.status; 原站 pay_record 待发放/已发放/
 * 审批拒绝词面 + 审批中补位): 1 待发放 → 2 审批中 (刀9 接) → 3 已发放 / 4 审批拒绝 (回可重发)。
 */
public enum PayrollPayBatchStatusEnum {

    PENDING(1, "待发放"),
    APPROVING(2, "审批中"),
    PAID(3, "已发放"),
    REJECTED(4, "审批拒绝");

    private final int code;
    private final String text;

    PayrollPayBatchStatusEnum(int code, String text) {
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
    public static PayrollPayBatchStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollPayBatchStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        PayrollPayBatchStatusEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
