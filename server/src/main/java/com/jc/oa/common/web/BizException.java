package com.jc.oa.common.web;

import lombok.Getter;

/**
 * 业务异常 — 全局唯一出口 GlobalExceptionHandler (工程细化 §1.2)。
 * 禁裸 try-catch 吞异常, 禁返回 null 当失败 (技术栈规范 §2.8-3)。
 */
@Getter
public class BizException extends RuntimeException {

    private final transient ErrorCode errorCode;

    public BizException(ErrorCode errorCode) {
        super(errorCode.message());
        this.errorCode = errorCode;
    }

    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
