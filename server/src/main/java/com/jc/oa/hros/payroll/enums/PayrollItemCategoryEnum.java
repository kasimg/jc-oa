package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 工资项目类别值域枚举 (1 应发 / 2 扣项) —— 写侧闸 SAL-1003 与视图 categoryText 单源。
 * 〔自研定案〕原站加项/减项词面〔bundle templateDetail〕; 本仓取「应发/扣项」大白话口径,
 * 三态 (加/减/不参与) 不存在 —— 参与应发/实发由四布尔属性独立驱动 (payroll.md §2.2)。
 */
public enum PayrollItemCategoryEnum {

    GROSS(1, "应发"),
    DEDUCTION(2, "扣项");

    private final int code;
    private final String text;

    PayrollItemCategoryEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 可空语义方法 (红线 10「查无」口径): null = 非码值, 调用方折 SAL-1003 */
    public static PayrollItemCategoryEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollItemCategoryEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表, 同 AttendancePunchTypeEnum.textOf 口径) */
    public static String textOf(Integer code) {
        PayrollItemCategoryEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
