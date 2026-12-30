package com.jc.oa.hros.adminass.enums;

import com.jc.oa.common.base.OaTexts;

/** 行政资产类别值域枚举 (V124 三档台账桩最小集; DB CHECK IN (1,2,3) 双钉) */
public enum AdminAssetCategoryEnum {

    OFFICE_DEVICE(1, "办公设备"),
    OFFICE_SUPPLY(2, "办公用品"),
    SEAL_LICENSE(3, "印章证照");

    private final int code;
    private final String text;

    AdminAssetCategoryEnum(int code, String text) {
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
    public static AdminAssetCategoryEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AdminAssetCategoryEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表, 同 PayrollMonthlyStatusEnum.textOf 口径) */
    public static String textOf(Integer code) {
        AdminAssetCategoryEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
