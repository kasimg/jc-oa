package com.jc.oa.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.jc.oa.common.web.BizException;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.dto.DemandAiPreviewResult;
import com.jc.oa.demand.dto.DemandAiSubmitResult;
import com.jc.oa.demand.dto.DemandCreateRequest;
import com.jc.oa.demand.service.DemandAiWriteService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * AI 需求正式提交服务: 点闸 (demand.use) + 幂等键占位/重放 + 需求域校验落单/通知 + 专项审计。
 * 同员工同键同体重放返回首次响应快照并单记重放审计; 同键异体 AI-0012; 校验失败释放占位可重试。
 */
@Service
@RequiredArgsConstructor
public class AiDemandSubmitService {

    private final DemandAiWriteService writeService;
    private final AiIdempotencyService idempotency;
    private final AiAuditService audit;
    private final PointGate gate;
    private final ObjectMapper objectMapper;

    /** 提交结果: body = 响应体原文串 (重放逐字节取首次快照), traceId = 信封 traceId */
    public record SubmitResult(String body, String traceId) {
    }

    /** 正式提交: 首次落响应快照并审计; 重放取首次快照并单记重放审计 */
    public SubmitResult submit(String idemKey, AiDemandRequest req) {
        AiKeyPrincipal principal = currentPrincipal();
        if (principal == null) throw AiErrorCode.UNAUTHORIZED.of();
        if (!gate.holds(DemandConstants.USE_POINT)) forbidden(principal);
        AiIdempotencyService.Claim claim = claimOf(idemKey, req, principal);
        if (claim.replayBody() != null) {
            return replay(principal, claim.replayBody());
        }
        DemandCreateRequest domainReq = AiDemandMapping.requestOf(req);
        DemandAiSubmitResult outcome = createOrRelease(claim.id(), principal, domainReq);
        return finish(principal, claim.id(), outcome);
    }

    private AiIdempotencyService.Claim claimOf(String idemKey, AiDemandRequest req,
            AiKeyPrincipal principal) {
        try {
            return idempotency.begin(idemKey, req, principal);
        } catch (BizException e) {
            audit.record(principal, AiConstants.OP_DEMAND_SUBMIT,
                    AiDemandMapping.paramsSubmit(false), rejectStatus(e), e.getErrorCode().code(),
                    e.getMessage(), List.of());
            throw e;
        }
    }

    private DemandAiSubmitResult createOrRelease(Long idemId, AiKeyPrincipal principal,
            DemandCreateRequest domainReq) {
        try {
            return writeService.submit(domainReq);
        } catch (RuntimeException e) {
            idempotency.release(idemId);
            audit.record(principal, AiConstants.OP_DEMAND_SUBMIT,
                    AiDemandMapping.paramsSubmit(false), AiStatusEnum.FAILED.name(),
                    AiErrorCode.SYSTEM_ERROR.code(), e.getMessage(), List.of());
            throw e;
        }
    }

    private SubmitResult finish(AiKeyPrincipal principal, Long idemId,
            DemandAiSubmitResult outcome) {
        AiResult<?> envelope = outcome.created()
                ? AiResult.ok(outcome.demand()) : needsInputEnvelope(outcome.preview());
        String body = json(envelope);
        if (outcome.created()) {
            idempotency.complete(idemId, body);
        } else {
            idempotency.release(idemId);
        }
        auditSubmit(principal, outcome, envelope);
        return new SubmitResult(body, traceIdOf(body));
    }

    private static AiResult<AiDemandPreviewView> needsInputEnvelope(DemandAiPreviewResult preview) {
        AiDemandPreviewView view = AiDemandMapping.previewViewOf(preview);
        String message = OaTexts.firstNonBlank(AiDemandMapping.firstIssueMessage(preview),
                AiErrorCode.DEMAND_NEEDS_INPUT.message());
        return AiResult.of(AiStatusEnum.NEEDS_INPUT, AiErrorCode.DEMAND_NEEDS_INPUT.code(),
                message, view, false);
    }

    private void auditSubmit(AiKeyPrincipal principal, DemandAiSubmitResult outcome,
            AiResult<?> envelope) {
        String errorReason = outcome.created() ? null
                : AiDemandMapping.firstIssueMessage(outcome.preview());
        List<String> bizCodes = outcome.created()
                ? List.of(OaTexts.text(outcome.demand().code())) : List.of();
        audit.record(principal, AiConstants.OP_DEMAND_SUBMIT,
                AiDemandMapping.paramsSubmit(false), envelope.status().name(), envelope.code(),
                errorReason, bizCodes);
    }

    private SubmitResult replay(AiKeyPrincipal principal, String body) {
        JsonNode root = readBody(body);
        String status = root.path("status").asText(AiStatusEnum.SUCCESS.name());
        String code = root.path("code").asText(AiConstants.OK_CODE);
        String demandCode = root.path("data").path("code").asText("");
        List<String> bizCodes = demandCode.isEmpty() ? List.of() : List.of(demandCode);
        audit.record(principal, AiConstants.OP_DEMAND_SUBMIT_REPLAY,
                AiDemandMapping.paramsSubmit(true), status, code, null, bizCodes);
        return new SubmitResult(body, root.path("traceId").asText(""));
    }

    private void forbidden(AiKeyPrincipal principal) {
        audit.record(principal, AiConstants.OP_DEMAND_SUBMIT,
                AiDemandMapping.paramsForbidden(), AiStatusEnum.FORBIDDEN.name(),
                AiErrorCode.FORBIDDEN.code(), AiErrorCode.FORBIDDEN.message(), List.of());
        throw AiErrorCode.FORBIDDEN.of();
    }

    private static String rejectStatus(BizException e) {
        return e.getErrorCode() == AiErrorCode.IDEMPOTENCY_IN_PROGRESS
                ? AiStatusEnum.FAILED.name() : AiStatusEnum.NEEDS_INPUT.name();
    }

    private String json(AiResult<?> envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI 需求提交响应序列化失败", e);
        }
    }

    private JsonNode readBody(String body) {
        try {
            return objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI 需求提交响应快照解析失败", e);
        }
    }

    private String traceIdOf(String body) {
        return readBody(body).path("traceId").asText("");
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
