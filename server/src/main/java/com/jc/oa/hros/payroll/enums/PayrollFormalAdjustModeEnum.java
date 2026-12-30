package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 转正调薪月规则值域枚举 (V152 hros_sal_group.formal_adjust_mode; 原站三档 bundle 实证):
 * 1 按正式工资(调薪后) / 2 按试用期工资(调薪前) / 3 前后混合 (按转正日分段)。
 * 刀5 生成计薪单对「计薪期间跨越转正日」的员工消费。
 */
public enum PayrollFormalAdjustModeEnum {

    AFTER_FORMAL(1, "按转正后工资"),
    BEFORE_FORMAL(2, "按转正前工资"),
    SPLIT(3, "前后分段");

    private final int code;
    private final String text;

    PayrollFormalAdjustModeEnum(int code, String text) {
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
    public static PayrollFormalAdjustModeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollFormalAdjustModeEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        PayrollFormalAdjustModeEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
