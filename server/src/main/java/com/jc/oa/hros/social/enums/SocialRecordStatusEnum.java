package com.jc.oa.hros.social.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 缴纳记录状态值域枚举 (V123 三档): 1 正常 / 2 欠缴 (登记/编辑可翻的业务值) /
 * 3 已停缴 (/stop 专属终态, 拒再改 SOC-1007; 〔台账桩裁剪〕无恢复缴纳动作)。
 */
public enum SocialRecordStatusEnum {

    NORMAL(1, "正常"),
    ARREARS(2, "欠缴"),
    STOPPED(3, "已停缴");

    private final int code;
    private final String text;

    SocialRecordStatusEnum(int code, String text) {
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
    public static SocialRecordStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (SocialRecordStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        SocialRecordStatusEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
