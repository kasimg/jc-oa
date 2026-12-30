package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 薪资行级编辑留痕来源值域枚举 (C-2 贴片刀 V240 hros_sal_monthly_edit_log.source; 定案 15 留痕多层②)。
 * 只插不改不删; append-only 痕的口径位 —— direct 固定列/手填部分持久值直改 · override 引擎列
 * 覆盖贴片写入 · revert 恢复 (用户点恢复 / 重算自动冲销, 区分落 reason)。
 */
public enum PayrollMonthlyEditSourceEnum {

    DIRECT(1, "手改"),
    OVERRIDE(2, "覆盖贴片"),
    REVERT(3, "恢复");

    private final int code;
    private final String text;

    PayrollMonthlyEditSourceEnum(int code, String text) {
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
    public static PayrollMonthlyEditSourceEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollMonthlyEditSourceEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表, 同 PayrollItemCategoryEnum.textOf 口径) */
    public static String textOf(Integer code) {
        PayrollMonthlyEditSourceEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
