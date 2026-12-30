package com.jc.oa.ai.factory;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.entity.AiAuditLogEntity;
import com.jc.oa.ai.entity.AiIdempotencyEntity;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.web.TraceIdFilter;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/**
 * AI 项目导入线实体造行单点: 幂等占位行与专项审计行 (写路径不经服务手搓实体)。
 */
@Component
public class AiProjectFactory {

    /** 幂等占位行 (response_json 空 = 处理中) */
    public AiIdempotencyEntity idempotencyRow(Long userId, String idemKey, String requestHash) {
        AiIdempotencyEntity row = new AiIdempotencyEntity();
        row.setUserId(userId);
        row.setIdemKey(idemKey);
        row.setRequestHash(requestHash);
        return row;
    }

    /** 专项审计行 (params/biz_codes 必须已是 JSON 串) */
    public AiAuditLogEntity auditRow(AiKeyPrincipal principal, String operation, String paramsJson,
            String resultStatus, String resultCode, String errorReason, List<String> bizCodes) {
        return auditRow(principal.principal().userId(), principal.keyId(), operation, paramsJson,
                resultStatus, resultCode, errorReason, bizCodes);
    }

    /** 专项审计行 (显式员工/密钥行, 供密钥失效拦截等认人前场景) */
    public AiAuditLogEntity auditRow(Long userId, Long keyId, String operation, String paramsJson,
            String resultStatus, String resultCode, String errorReason, List<String> bizCodes) {
        AiAuditLogEntity row = new AiAuditLogEntity();
        row.setUserId(userId);
        row.setKeyId(keyId);
        row.setSource(AiConstants.AUDIT_SOURCE);
        String traceId = MDC.get(TraceIdFilter.MDC_KEY);
        row.setTraceId(OaTexts.hasText(traceId) ? traceId : "");
        row.setOperation(operation);
        row.setParams(OaTexts.hasText(paramsJson) ? paramsJson : "{}");
        row.setResultStatus(resultStatus);
        row.setResultCode(resultCode);
        row.setErrorReason(truncate(errorReason));
        row.setBizCodes(OaJsonb.write(bizCodes == null ? List.of() : bizCodes));
        return row;
    }

    private static String truncate(String value) {
        if (value == null || value.length() <= AiConstants.ERROR_REASON_MAX) {
            return value;
        }
        return value.substring(0, AiConstants.ERROR_REASON_MAX);
    }
}
