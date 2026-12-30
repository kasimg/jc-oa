package com.jc.oa.hros.contract.enums;

import com.jc.oa.common.base.OaTexts;

/** 合同类型值域枚举 (V122 三档自研最小集; DB CHECK IN (1,2,3) 双钉) */
public enum EcontractTypeEnum {

    LABOR(1, "劳动合同"),
    NDA(2, "保密协议"),
    INTERNSHIP(3, "实习协议");

    private final int code;
    private final String text;

    EcontractTypeEnum(int code, String text) {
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
    public static EcontractTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (EcontractTypeEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表, 同 PayrollMonthlyStatusEnum.textOf 口径) */
    public static String textOf(Integer code) {
        EcontractTypeEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
