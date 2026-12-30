package com.jc.oa.accounting;

import com.jc.oa.common.web.ErrorCode;

/**
 * 项目全期预估与经营核算错误码 (ACC-xxxx): 录入校验失败 / 原预估不可覆盖 / 项目不可见。
 * HTTP 恒 200 + envelope code, 与全域一致。
 */
public enum ProjectAccountingErrorCode implements ErrorCode {

    /** ACC-0001 预估/确认信息不完整或格式不正确 */
    FORM_INVALID("ACC-0001", "预估信息不完整或格式不正确"),

    /** ACC-0002 原始预估已录入, 不可覆盖 (原始预估始终保留) */
    ORIGINAL_LOCKED("ACC-0002", "原始预估已录入，不可覆盖"),

    /** ACC-0003 项目不存在或无权操作 */
    NOT_FOUND("ACC-0003", "项目不存在或无权操作"),

    /** ACC-0004 预估依据/确认依据必填 */
    BASIS_REQUIRED("ACC-0004", "请填写业务依据");

    private final String code;
    private final String message;

    ProjectAccountingErrorCode(String code, String message) {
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
