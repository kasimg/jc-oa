package com.jc.oa.common.web;

import org.slf4j.MDC;

/**
 * 统一响应 envelope (工程细化 §1.2, 定案 Q4-A):
 * 业务接口 HTTP 恒 200, body = { code, message, data, traceId }。
 * code 成功恒 "OK"; 4xx/5xx 只留框架层。
 */
public record ApiResult<T>(String code, String message, T data, String traceId) {

    /** 字面量单源 {@link WebConstants#OK_CODE} (public API 保形) */
    public static final String OK = WebConstants.OK_CODE;

    public static <T> ApiResult<T> ok(T data) {
        return of(OK, WebConstants.OK_TEXT, data);
    }

    public static <T> ApiResult<T> of(String code, String message, T data) {
        return new ApiResult<>(code, message, data, MDC.get(TraceIdFilter.MDC_KEY));
    }

    public static <T> ApiResult<T> fail(ErrorCode errorCode) {
        return of(errorCode.code(), errorCode.message(), null);
    }

    public static <T> ApiResult<T> fail(ErrorCode errorCode, String message) {
        return of(errorCode.code(), message, null);
    }
}
