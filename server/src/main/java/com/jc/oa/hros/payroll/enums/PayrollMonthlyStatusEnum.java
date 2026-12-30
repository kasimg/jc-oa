package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 计薪单状态机值域枚举 (V120 第二刀定案; 语义参照原站 company_month/status 流水〔未取证,
 * payroll.md §5 缺口3〕自研简化三态):
 * 1 待计算 (生成初始 / 取消确认回落 / 人工改值置 dirty) → 2 已计算 → 3 已确认锁定。
 * 非法迁移一律 SAL-104x 代码闸 (DB CHECK 维持 1~9 宽栏, 同 V118 风格)。
 */
public enum PayrollMonthlyStatusEnum {

    PENDING(1, "待计算"),
    CALCULATED(2, "已计算"),
    LOCKED(3, "已确认锁定");

    private final int code;
    private final String text;

    PayrollMonthlyStatusEnum(int code, String text) {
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
    public static PayrollMonthlyStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollMonthlyStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表, 同 PayrollItemCategoryEnum.textOf 口径) */
    public static String textOf(Integer code) {
        PayrollMonthlyStatusEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
