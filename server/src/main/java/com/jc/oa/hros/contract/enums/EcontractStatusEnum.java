package com.jc.oa.hros.contract.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 合同状态值域枚举 (四档展示态; DB 只存 1 履行中 / 4 已解除两态)。
 * 〔台账桩裁剪〕2 即将到期 / 3 已到期由读时按到期日现算 (EcontractMapping.displayStatus),
 * 不设定时任务翻转、不落库 —— 语义见 V122 头注。
 */
public enum EcontractStatusEnum {

    ACTIVE(1, "履行中"),
    EXPIRING(2, "即将到期"),
    EXPIRED(3, "已到期"),
    TERMINATED(4, "已解除");

    private final int code;
    private final String text;

    EcontractStatusEnum(int code, String text) {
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
    public static EcontractStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (EcontractStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        EcontractStatusEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
