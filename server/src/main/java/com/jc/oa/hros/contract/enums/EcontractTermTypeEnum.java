package com.jc.oa.hros.contract.enums;

import com.jc.oa.common.base.OaTexts;

/** 合同期限类型值域枚举 (1 固定期限必填到期日 / 2 无固定期限不落到期日; DB CHECK IN (1,2) 双钉)。
 *  成员名带 TERM_ 前缀 = 避开全仓枚举词表指址的裸 FIXED (AssetKindEnum「修复」) */
public enum EcontractTermTypeEnum {

    TERM_FIXED(1, "固定期限"),
    TERM_OPEN(2, "无固定期限");

    private final int code;
    private final String text;

    EcontractTermTypeEnum(int code, String text) {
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
    public static EcontractTermTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (EcontractTermTypeEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        EcontractTermTypeEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
