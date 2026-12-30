package com.jc.oa.common.web;

import jakarta.validation.ConstraintViolationException;
import com.jc.oa.common.file.FileErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.security.access.AccessDeniedException;

/**
 * 异常唯一出口 (工程细化 §1.2 / 技术栈规范 §2.8-3):
 * 业务异常 → HTTP 200 + envelope 错误码; 框架层 4xx/5xx 包 envelope 返回对应状态码。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 业务异常: 恒 200, code = 错误码 */
    @ExceptionHandler(BizException.class)
    public ApiResult<Void> onBiz(BizException e) {
        log.warn(WebConstants.LOG_BIZ_ERROR, e.getErrorCode().code(), e.getMessage());
        return ApiResult.fail(e.getErrorCode(), e.getMessage());
    }

    /** body/form 校验失败 (MethodArgumentNotValidException 为其子类) */
    @ExceptionHandler(BindException.class)
    public ApiResult<Void> onBind(BindException e) {
        String detail = e.getBindingResult().getFieldErrors().stream().findFirst()
                .map(fe -> fe.getField() + WebConstants.SEP_SPACE + fe.getDefaultMessage())
                .orElseGet(() -> e.getBindingResult().getGlobalErrors().stream().findFirst()
                        .map(ge -> ge.getDefaultMessage()).orElse(WebConstants.ERR_VALIDATION));
        return ApiResult.fail(CommonErrorCode.VALIDATION_FAILED, detail);
    }

    /** @RequestParam / @PathVariable 上的方法级约束校验失败 */
    @ExceptionHandler(ConstraintViolationException.class)
    public ApiResult<Void> onConstraint(ConstraintViolationException e) {
        String detail = e.getConstraintViolations().stream().findFirst()
                .map(v -> v.getPropertyPath() + WebConstants.SEP_SPACE + v.getMessage()).orElse(WebConstants.ERR_VALIDATION);
        return ApiResult.fail(CommonErrorCode.VALIDATION_FAILED, detail);
    }

    /**
     * 请求体不可读 / 参数缺失 / 类型不匹配 / 媒体类型不支持 → COMMON-0001。
     * HttpMediaTypeNotSupportedException (如登录误用表单编码 body) 一并归参数类信封:
     * 恒 HTTP 200 + 既有 COMMON-0001, 不再漏成 SYS-500 (波次二登记缺口, 2026-10-22);
     * JSON 正常轨不受影响 (媒体类型匹配时走不到本分支)。
     * detail 点名参数 (类型不匹配/缺参), 与 onBind 的 field+message 同风格 —— 兜底句
     * 「参数校验失败」不点名, 前端无从下手 (2026-11-06 基地任务页签 mock id 排障教训)。
     */
    @ExceptionHandler({HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMediaTypeNotSupportedException.class})
    public ApiResult<Void> onUnreadable(Exception e) {
        log.debug(WebConstants.LOG_BAD_REQUEST, e.getMessage());
        return ApiResult.fail(CommonErrorCode.VALIDATION_FAILED, detailOf(e));
    }

    /** 参数类异常 detail: 类型不匹配/缺参点名参数, 其余回落通用句 */
    private static String detailOf(Exception e) {
        if (e instanceof MethodArgumentTypeMismatchException mismatch) {
            return String.format(WebConstants.ERR_TYPE_MISMATCH, mismatch.getName());
        }
        if (e instanceof MissingServletRequestParameterException missing) {
            return String.format(WebConstants.ERR_PARAM_MISSING, missing.getParameterName());
        }
        return WebConstants.ERR_VALIDATION;
    }

    /** 上传超限 (multipart 大小闸) → FILE-0003, 仍 200 envelope, 禁漏成 500 (E5) */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ApiResult<Void> onTooLarge(MaxUploadSizeExceededException e) {
        log.debug(WebConstants.LOG_TOO_LARGE, e.getMessage());
        return ApiResult.fail(FileErrorCode.TOO_LARGE);
    }

    /** 路由不存在: 框架层 404, 包 envelope */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResult<Void>> onNoResource(NoResourceFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResult.fail(CommonErrorCode.NOT_FOUND));
    }

    /** 方法不匹配: 框架层 405, 包 envelope (专用码, 不借用 NOT_FOUND) */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResult<Void>> onMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ApiResult.fail(CommonErrorCode.METHOD_NOT_ALLOWED));
    }

    /** 未捕获异常: 框架层 500, code=SYS-500, traceId 必在 (T3 反例验收) */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResult<Void>> onAny(Exception e) {
        log.error(WebConstants.LOG_UNHANDLED, e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResult.fail(CommonErrorCode.SYSTEM_ERROR));
    }

    /** @PreAuthorize 拒绝: 重抛交回 Spring Security → 403 envelope (AUTH-403), 禁吞成 500 */
    @ExceptionHandler(AccessDeniedException.class)
    public void onAccessDenied(AccessDeniedException e)
            throws AccessDeniedException {
        throw e;
    }
}
