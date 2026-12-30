package com.jc.oa.ai.service;

import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.security.AiKeyPrincipal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** AI 结算接口读键过闸裁决: 整键不发 (narrowed=null) 落 FORBIDDEN 审计并抛 403 AI-0008。 */
@Component
@RequiredArgsConstructor
public class AiSettleGuard {

    private final AiAuditService audit;

    public void requireReadable(AiKeyPrincipal principal, String operation, String params,
            Object narrowed) {
        if (narrowed != null) {
            return;
        }
        audit.record(principal, operation, params, AiStatusEnum.FORBIDDEN.name(),
                AiErrorCode.FORBIDDEN.code(), AiErrorCode.FORBIDDEN.message(), List.of());
        throw AiErrorCode.FORBIDDEN.of();
    }
}
