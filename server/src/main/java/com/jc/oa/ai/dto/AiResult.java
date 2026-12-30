package com.jc.oa.ai.dto;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.common.web.TraceIdFilter;
import org.slf4j.MDC;

/**
 * AI 层统一信封: status/code/message/data/retryable/traceId (现有 OA 信封不动)。
 */
public record AiResult<T>(AiStatusEnum status, String code, String message, T data,
        boolean retryable, String traceId) {

    /** 成功信封: SUCCESS / OK / 成功 / retryable=false / MDC traceId */
    public static <T> AiResult<T> ok(T data) {
        return new AiResult<>(AiStatusEnum.SUCCESS, AiConstants.OK_CODE, AiConstants.OK_TEXT,
                data, false, MDC.get(TraceIdFilter.MDC_KEY));
    }

    /** 补充输入信封: NEEDS_INPUT / AI-0009 / data 保留逐项结果 / retryable=false */
    public static <T> AiResult<T> needInput(T data) {
        return new AiResult<>(AiStatusEnum.NEEDS_INPUT, AiErrorCode.RESOLVE_NEEDS_INPUT.code(),
                AiErrorCode.RESOLVE_NEEDS_INPUT.message(), data, false,
                MDC.get(TraceIdFilter.MDC_KEY));
    }

    /** 通用信封工厂: 指定 status/code/message/data/retryable, traceId 取 MDC */
    public static <T> AiResult<T> of(AiStatusEnum status, String code, String message, T data,
            boolean retryable) {
        return new AiResult<>(status, code, message, data, retryable, MDC.get(TraceIdFilter.MDC_KEY));
    }

    /** 失败信封 (data 恒 null) */
    public static <T> AiResult<T> fail(AiStatusEnum status, String code, String message,
            boolean retryable) {
        return new AiResult<>(status, code, message, null, retryable,
                MDC.get(TraceIdFilter.MDC_KEY));
    }
}
