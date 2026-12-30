package com.jc.oa.ai.service;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.entity.AiIdempotencyEntity;
import com.jc.oa.common.base.OaTexts;
import org.springframework.stereotype.Component;

/**
 * AI 幂等规则校验 (外置自 AiIdempotencyService): 头形状 AI-0003 / 同键异体 AI-0012 / 处理中 AI-0013。
 */
@Component
public class AiIdempotencyValidator {

    /** 头校验: 去空白后非空且 ≤100 字, 否则 AI-0003 */
    public String requireKey(String idemKey) {
        String key = OaTexts.trim(idemKey);
        if (!OaTexts.hasText(key) || key.length() > AiConstants.IDEMPOTENCY_KEY_MAX) {
            throw AiErrorCode.VALIDATION_FAILED.of("Idempotency-Key 必填且不超过 100 字");
        }
        return key;
    }

    /** 同键请求体指纹须一致, 否则 AI-0012 */
    public void assertSameRequest(AiIdempotencyEntity row, String hash) {
        if (!hash.equals(OaTexts.trim(row.getRequestHash()))) {
            throw AiErrorCode.IDEMPOTENCY_CONFLICT.of();
        }
    }

    /** 首次处理须已完成 (response_json 非空), 否则 AI-0013 */
    public void assertCompleted(AiIdempotencyEntity row) {
        if (!OaTexts.hasText(row.getResponseJson())) {
            throw AiErrorCode.IDEMPOTENCY_IN_PROGRESS.of();
        }
    }
}
