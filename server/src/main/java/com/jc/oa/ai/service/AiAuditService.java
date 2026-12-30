package com.jc.oa.ai.service;

import com.jc.oa.ai.factory.AiProjectFactory;
import com.jc.oa.ai.security.AiKeyPrincipal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * AI 专项审计落库 (V331 ai_audit_log): 独立 REQUIRES_NEW 事务, 插入失败只 warn 不反噬业务 (照 OpLogWriter)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiAuditService {

    private final AiAuditWriter auditWriter;
    private final AiProjectFactory factory;

    /** 落一行审计 (认人结果); paramsJson 必须是已序列化 JSON 串, bizCodes 由 OaJsonb 统一序列化 */
    public void record(AiKeyPrincipal principal, String operation, String paramsJson,
            String resultStatus, String resultCode, String errorReason, List<String> bizCodes) {
        if (principal == null) {
            return;
        }
        record(principal.principal().userId(), principal.keyId(), operation, paramsJson,
                resultStatus, resultCode, errorReason, bizCodes);
    }

    /** 落一行审计 (显式员工/密钥行, 供密钥失效拦截等认人前场景) */
    public void record(Long userId, Long keyId, String operation, String paramsJson,
            String resultStatus, String resultCode, String errorReason, List<String> bizCodes) {
        try {
            auditWriter.insert(factory.auditRow(userId, keyId, operation, paramsJson,
                    resultStatus, resultCode, errorReason, bizCodes));
        } catch (Exception e) {
            log.warn("AI 审计落库失败 operation={}", operation, e);
        }
    }
}
