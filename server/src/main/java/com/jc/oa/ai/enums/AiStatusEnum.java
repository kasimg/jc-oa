package com.jc.oa.ai.enums;

/**
 * AI 信封状态词表 (§二 拍板); PROCESSING 仅占词位, 本线不产出。
 */
public enum AiStatusEnum {
    SUCCESS,
    PARTIAL_SUCCESS,
    NEEDS_INPUT,
    FORBIDDEN,
    FAILED,
    PROCESSING
}
