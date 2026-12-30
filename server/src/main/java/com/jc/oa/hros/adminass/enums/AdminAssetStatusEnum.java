package com.jc.oa.hros.adminass.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 行政资产状态值域枚举 (V124 三档): 1 在用 / 2 闲置 (登记默认) / 3 报废 (终态 ADM-1006)。
 * 状态只经 领用/归还/报废 三动作口流转, save 不碰 (同招聘候选人「建档/编辑不碰状态」口径)。
 * 成员名带 A_ 前缀 = 避开全仓枚举词表指址冲突。
 */
public enum AdminAssetStatusEnum {

    A_IN_USE(1, "在用"),
    A_IDLE(2, "闲置"),
    A_SCRAPPED(3, "报废");

    private final int code;
    private final String text;

    AdminAssetStatusEnum(int code, String text) {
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
    public static AdminAssetStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AdminAssetStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        AdminAssetStatusEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
