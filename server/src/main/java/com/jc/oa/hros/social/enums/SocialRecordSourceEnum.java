package com.jc.oa.hros.social.enums;

import lombok.RequiredArgsConstructor;

/** 台账来源 (V227 source 列; 1a 刀 V248 起 2 = 计薪生成联动, 联动只写自己的行, 手录行不碰)。 */
@RequiredArgsConstructor
public enum SocialRecordSourceEnum {

    MANUAL(1, "手录"),
    PAYROLL(2, "计薪联动");

    private final int code;
    @SuppressWarnings("unused")
    private final String text;

    public int code() {
        return code;
    }
}
