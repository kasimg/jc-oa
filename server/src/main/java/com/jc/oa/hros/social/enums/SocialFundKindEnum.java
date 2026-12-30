package com.jc.oa.hros.social.enums;

import com.jc.oa.common.base.OaTexts;

/** 险种值域枚举 (V123 两档台账桩最小集; DB CHECK IN (1,2) 双钉) */
public enum SocialFundKindEnum {

    SOCIAL_INSURANCE(1, "社保"),
    HOUSING_FUND(2, "公积金");

    private final int code;
    private final String text;

    SocialFundKindEnum(int code, String text) {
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
    public static SocialFundKindEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (SocialFundKindEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表, 同 PayrollMonthlyStatusEnum.textOf 口径) */
    public static String textOf(Integer code) {
        SocialFundKindEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
