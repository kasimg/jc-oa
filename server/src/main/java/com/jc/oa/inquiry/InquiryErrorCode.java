package com.jc.oa.inquiry;

import com.jc.oa.common.web.ErrorCode;

/**
 * 询报价记录域错误码 (INQ-0001~0005): 业务失败走 envelope code, HTTP 恒 200.
 */
public enum InquiryErrorCode implements ErrorCode {

    /** INQ-0001 询报价记录不存在 (含逻辑删) */
    NOT_FOUND("INQ-0001", "询报价记录不存在"),

    /** INQ-0002 表单字段不合法 (文案由调用点占位传入) */
    FORM_INVALID("INQ-0002", "{}"),

    /** INQ-0003 关联的客户档案不存在或已删除 */
    CUSTOMER_NOT_FOUND("INQ-0003", "客户不存在或已删除"),

    /** INQ-0004 关联的项目编号不存在 */
    PROJECT_NOT_FOUND("INQ-0004", "项目编号不存在"),

    /** INQ-0005 当前状态不支持该操作 (文案由调用点占位传入) */
    STATUS_INVALID("INQ-0005", "{}");

    private final String code;
    private final String message;

    InquiryErrorCode(String code, String message) {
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
