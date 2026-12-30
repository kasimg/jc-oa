package com.jc.oa.inquiry.enums;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.inquiry.InquiryTexts;

/**
 * 询报价状态 (inquiry_quote.status, V383): 0 跟进中 / 1 已成交(已关联项目) / 2 未成交.
 * 非法迁移: 未成交不可再关联项目; 已成交不可再标记未成交.
 */
public enum InquiryStatusEnum {

    OPEN(0, InquiryTexts.STATE_OPEN),
    WON(1, InquiryTexts.STATE_WON),
    LOST(2, InquiryTexts.STATE_LOST);

    private final int code;
    private final String text;

    InquiryStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 枚举 (null/未知 → null) */
    public static InquiryStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (InquiryStatusEnum item : values()) {
            if (item.code == code) {
                return item;
            }
        }
        return null;
    }

    /** 码 → 文案 (脏码兜空串) */
    public static String textOf(Integer code) {
        InquiryStatusEnum item = ofCode(code);
        return item == null ? OaConstants.EMPTY : item.text;
    }
}
