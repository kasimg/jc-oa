package com.jc.oa.ai.controller;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.common.web.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * AI 口异常唯一出口 (先于 GlobalExceptionHandler): AI 认人/入参/业务异常一律 AI 信封;
 * 入参类与域业务拒 HTTP 200 + NEEDS_INPUT, 未预期异常 HTTP 500 + FAILED + retryable=true。
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {AiController.class, AiAttendanceScheduleController.class})
public class AiExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ResponseEntity<AiResult<Void>> onBiz(BizException e) {
        if (e.getErrorCode() instanceof AiErrorCode aiCode) {
            if (aiCode == AiErrorCode.IDEMPOTENCY_IN_PROGRESS) {
                return ResponseEntity.ok(AiResult.fail(AiStatusEnum.FAILED, aiCode.code(),
                        e.getMessage(), true));
            }
            boolean forbidden = aiCode == AiErrorCode.FORBIDDEN
                    || aiCode == AiErrorCode.SENSITIVE_CONFIRM_REQUIRED;
            AiStatusEnum status = forbidden ? AiStatusEnum.FORBIDDEN : AiStatusEnum.NEEDS_INPUT;
            AiResult<Void> body = AiResult.fail(status, aiCode.code(), e.getMessage(), false);
            return forbidden
                    ? ResponseEntity.status(HttpStatus.FORBIDDEN).body(body)
                    : ResponseEntity.ok(body);
        }
        log.error("AI 口非预期业务异常", e);
        return ResponseEntity.ok(AiResult.fail(AiStatusEnum.FAILED, AiErrorCode.SYSTEM_ERROR.code(),
                AiErrorCode.SYSTEM_ERROR.message(), true));
    }

    /** body/form 校验失败 (MethodArgumentNotValidException 为其子类) 等入参类异常 → AI-0003 */
    @ExceptionHandler({BindException.class, HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMediaTypeNotSupportedException.class})
    public AiResult<Void> onBadRequest(Exception e) {
        String message = AiErrorCode.VALIDATION_FAILED.of(detailOf(e)).getMessage();
        return AiResult.fail(AiStatusEnum.NEEDS_INPUT, AiErrorCode.VALIDATION_FAILED.code(),
                message, false);
    }

    /** 首条字段原因; 表单级/框架异常走中文兜底 */
    private static String detailOf(Exception e) {
        if (e instanceof BindException bind) {
            return bind.getBindingResult().getFieldErrors().stream().findFirst()
                    .map(fe -> joinFieldMessage(fe.getField(), fe.getDefaultMessage()))
                    .orElseGet(() -> bind.getBindingResult().getGlobalErrors().stream().findFirst()
                            .map(ge -> ge.getDefaultMessage())
                            .orElse(AiConstants.TEXT_VALIDATION_FAILED));
        }
        return e instanceof HttpMessageNotReadableException
                ? AiConstants.TEXT_BAD_JSON : AiConstants.TEXT_BAD_PARAM;
    }

    /** 字段名与提示拼接去重: 提示已以「<field> 」开头则不再重复拼 */
    private static String joinFieldMessage(String field, String message) {
        if (message == null) {
            return field;
        }
        return message.equals(field) || message.startsWith(field + " ")
                ? message : field + " " + message;
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<AiResult<Void>> onAny(Exception e) {
        log.error("AI 口未预期异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(AiResult.fail(AiStatusEnum.FAILED, AiErrorCode.SYSTEM_ERROR.code(),
                        AiErrorCode.SYSTEM_ERROR.message(), true));
    }
}
