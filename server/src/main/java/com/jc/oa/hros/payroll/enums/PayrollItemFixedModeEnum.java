package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 固定值类型薪资项目分类 (V281, 方案 D13/D32/D39): 基准值 = 逐人住薪资档案、进基准表格、
 * 月度单锁格、每次重算按档案现值重取; 每月手填 = 不进基准表格、月度单可直接填、任何重算不动
 * (初值 = 项目统一金额, 没有就是 0, 不取个人档案)。仅计算类型 = 固定值 (value_kind=1) 适用,
 * 其它类型恒基准值。
 */
public enum PayrollItemFixedModeEnum {

    BASE(1, "基准值"),
    MONTHLY(2, "每月手填");

    private final int code;
    private final String text;

    PayrollItemFixedModeEnum(int code, String text) {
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
    public static PayrollItemFixedModeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollItemFixedModeEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串, 同 PayrollItemValueKindEnum.textOf 口径) */
    public static String textOf(Integer code) {
        PayrollItemFixedModeEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}