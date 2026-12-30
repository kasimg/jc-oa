package com.jc.oa.wecom;

import com.jc.oa.common.web.ErrorCode;

/**
 * 企微客户群群发域错误码 (WECOM-0001~0004)。
 * 业务失败一律 HTTP 200 + envelope code, 不用 4xx 表达 (401/403 归 security 链与写闸)。
 */
public enum WecomErrorCode implements ErrorCode {

    /** WECOM-0001 群发未配置 (WECOM_CORP_ID / WECOM_SECRET 任一为空; 用户主动动作须显式失败不静默) */
    NOT_CONFIGURED("WECOM-0001", "企微群发未配置，请联系管理员"),

    /** WECOM-0002 上游报错 (两 {} 依次吃 errcode 与 errmsg 原文; 本地外呼/解析失败 errcode 槽落 -1) */
    UPSTREAM("WECOM-0002", "企业微信接口报错 errcode={} errmsg={}"),

    /** WECOM-0003 表单无效 (必填缺失 / 群 id 空元素) */
    FORM_INVALID("WECOM-0003", "群发参数无效，请检查客户群 ID 与发送人"),

    /** WECOM-0004 内容超 4000 字节 (UTF-8; 不自动拆分, 由调用方精简) */
    CONTENT_TOO_LONG("WECOM-0004", "群发内容超 4000 字节（UTF-8），请精简后重发");

    private final String code;
    private final String message;

    WecomErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}