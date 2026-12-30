package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 薪资档案版本来源值域枚举 (V151 hros_sal_archive.source): 1 定薪 (首版) / 2 调薪 (追加版)。
 * 原站定薪弹窗 fix_wage_record 与调薪 salary_config_change 两入口, 本仓同构落同表分来源。
 */
public enum PayrollArchiveSourceEnum {

    FIX(1, "定薪"),
    ADJUST(2, "调薪");

    private final int code;
    private final String text;

    PayrollArchiveSourceEnum(int code, String text) {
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
    public static PayrollArchiveSourceEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollArchiveSourceEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        PayrollArchiveSourceEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
