package com.jc.oa.ai.service;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiDemandPreviewView;
import com.jc.oa.ai.dto.AiDemandRequest;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.mapping.AiDemandMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.dto.DemandAiPreviewResult;
import com.jc.oa.demand.service.DemandAiPreviewQuery;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * AI 需求预检服务: 点闸 (demand.use) + 需求域零副作用预检 + 专项审计。
 * 成功返回 SUCCESS/OK; 任一项待补返回 NEEDS_INPUT + AI-0016 并保留 data.issues。
 */
@Service
@RequiredArgsConstructor
public class AiDemandPreviewService {

    private final DemandAiPreviewQuery previewQuery;
    private final AiAuditService audit;
    private final PointGate gate;

    /** 预检不落业务记录: 仅返回可提交性与缺失/错误项, 并留审计 */
    public AiResult<AiDemandPreviewView> preview(AiDemandRequest req) {
        AiKeyPrincipal principal = currentPrincipal();
        if (principal == null) throw AiErrorCode.UNAUTHORIZED.of();
        if (!gate.holds(DemandConstants.USE_POINT)) forbidden(principal);
        DemandAiPreviewResult result = previewQuery.preview(AiDemandMapping.requestOf(req));
        AiDemandPreviewView view = AiDemandMapping.previewViewOf(result);
        AiResult<AiDemandPreviewView> envelope = envelopeOf(result, view);
        String errorReason = result.submittable() ? null : AiDemandMapping.firstIssueMessage(result);
        audit.record(principal, AiConstants.OP_DEMAND_PREVIEW,
                AiDemandMapping.paramsPreview(result), envelope.status().name(), envelope.code(),
                errorReason, List.of());
        return envelope;
    }

    private static AiResult<AiDemandPreviewView> envelopeOf(DemandAiPreviewResult result,
            AiDemandPreviewView view) {
        if (result.submittable()) {
            return AiResult.ok(view);
        }
        String message = OaTexts.firstNonBlank(AiDemandMapping.firstIssueMessage(result),
                AiErrorCode.DEMAND_NEEDS_INPUT.message());
        return AiResult.of(AiStatusEnum.NEEDS_INPUT, AiErrorCode.DEMAND_NEEDS_INPUT.code(),
                message, view, false);
    }

    private void forbidden(AiKeyPrincipal principal) {
        audit.record(principal, AiConstants.OP_DEMAND_PREVIEW,
                AiDemandMapping.paramsForbidden(), AiStatusEnum.FORBIDDEN.name(),
                AiErrorCode.FORBIDDEN.code(), AiErrorCode.FORBIDDEN.message(), List.of());
        throw AiErrorCode.FORBIDDEN.of();
    }

    private static AiKeyPrincipal currentPrincipal() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            Object value = attrs.getRequest().getAttribute(AiConstants.ATTR_KEY_PRINCIPAL);
            if (value instanceof AiKeyPrincipal principal) {
                return principal;
            }
        }
        return null;
    }
}
