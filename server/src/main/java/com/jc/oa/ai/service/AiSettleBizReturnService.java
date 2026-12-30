package com.jc.oa.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.mapping.AiSettleMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.ai.security.AiPrincipalHolder;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.web.BizException;
import com.jc.oa.settle.SettleBizReturnConstants;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleBizReturnBatchView;
import com.jc.oa.settle.dto.SettleBizReturnPreviewView;
import com.jc.oa.settle.dto.SettleBizReturnRequest;
import com.jc.oa.settle.service.SettleBizReturnService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * AI 商务退回服务: 点闸 (settle.reject) + 复用 OA 商务退回核心服务 + Idempotency-Key 幂等重放 +
 * 状态/版本快照强制 + 专项审计。外部 Agent 以密钥所属员工本人身份运行, 无特权代办。
 */
@Service
@RequiredArgsConstructor
public class AiSettleBizReturnService {

    private final SettleBizReturnService returnService;
    private final AiIdempotencyService idempotency;
    private final AiAuditService audit;
    private final PointGate gate;
    private final ObjectMapper objectMapper;

    /** 批量执行结果: body = 响应体原文串, traceId = 信封 traceId */
    public record BatchResult(String body, String traceId) {
    }

    /** 预检: 全部可退 SUCCESS; 存在需确认/快照漂移/不可退 NEEDS_INPUT + AI-0019 (data 保留完整明细) */
    public AiResult<SettleBizReturnPreviewView> preview(SettleBizReturnRequest req) {
        AiKeyPrincipal principal = AiPrincipalHolder.current();
        if (principal == null) throw AiErrorCode.UNAUTHORIZED.of();
        String op = AiConstants.OP_SETTLE_RETURN_PREVIEW;
        String params = AiSettleMapping.paramsReturn(req);
        requireRejectPoint(principal, op, params);
        SettleBizReturnPreviewView view;
        try {
            view = returnService.preview(req);
        } catch (BizException e) {
            throw translated(principal, op, params, e);
        }
        boolean ok = AiSettleMapping.allReversible(view);
        AiResult<SettleBizReturnPreviewView> envelope = ok
                ? AiResult.ok(view)
                : AiResult.of(AiStatusEnum.NEEDS_INPUT, AiErrorCode.SETTLE_RETURN_NEEDS_INPUT.code(),
                        AiErrorCode.SETTLE_RETURN_NEEDS_INPUT.message(), view, false);
        String reason = ok ? null : AiSettleMapping.firstPreviewBlock(view);
        audit.record(principal, op, params, envelope.status().name(), envelope.code(), reason,
                AiSettleMapping.previewCodes(view));
        return envelope;
    }

    /** 正式执行: 必填 Idempotency-Key + 每单状态/版本快照; 同键同体重放, 同键异体冲突 */
    public BatchResult returnBatch(String idemKey, SettleBizReturnRequest req) {
        AiKeyPrincipal principal = AiPrincipalHolder.current();
        if (principal == null) throw AiErrorCode.UNAUTHORIZED.of();
        String op = AiConstants.OP_SETTLE_RETURN_BATCH;
        String params = AiSettleMapping.paramsReturn(req);
        requireRejectPoint(principal, op, params);
        AiIdempotencyService.Claim claim = claimOf(idemKey, req, principal, op, params);
        if (claim.replayBody() != null) {
            return replay(principal, claim.replayBody(), params);
        }
        SettleBizReturnBatchView view;
        try {
            view = returnService.execute(req, true);
        } catch (BizException e) {
            idempotency.release(claim.id());
            throw translated(principal, op, params, e);
        } catch (RuntimeException e) {
            String body = json(AiResult.fail(AiStatusEnum.FAILED,
                    AiErrorCode.SYSTEM_ERROR.code(), AiErrorCode.SYSTEM_ERROR.message(), true));
            idempotency.complete(claim.id(), body);
            audit.record(principal, op, params, AiStatusEnum.FAILED.name(),
                    AiErrorCode.SYSTEM_ERROR.code(), e.getMessage(), List.of());
            return new BatchResult(body, AiSettleMapping.replayInfo(objectMapper, body).traceId());
        }
        AiResult<SettleBizReturnBatchView> envelope = batchEnvelope(view);
        String body = json(envelope);
        idempotency.complete(claim.id(), body);
        audit.record(principal, op, params, envelope.status().name(), envelope.code(),
                AiSettleMapping.firstBatchBlock(view), AiSettleMapping.appliedCodes(view));
        return new BatchResult(body, AiSettleMapping.replayInfo(objectMapper, body).traceId());
    }

    private AiIdempotencyService.Claim claimOf(String idemKey, SettleBizReturnRequest req,
            AiKeyPrincipal principal, String op, String params) {
        try {
            return idempotency.begin(idemKey, req, principal);
        } catch (BizException e) {
            audit.record(principal, op, params, rejectStatus(e), e.getErrorCode().code(),
                    e.getMessage(), List.of());
            throw e;
        }
    }

    private BatchResult replay(AiKeyPrincipal principal, String body, String params) {
        AiSettleMapping.ReplayInfo info = AiSettleMapping.replayInfo(objectMapper, body);
        audit.record(principal, AiConstants.OP_SETTLE_RETURN_BATCH_REPLAY, params, info.status(),
                info.code(), null, info.codes());
        return new BatchResult(body, info.traceId());
    }

    private void requireRejectPoint(AiKeyPrincipal principal, String op, String params) {
        if (gate.holds(SettleConstants.REJECT_POINT)) {
            return;
        }
        audit.record(principal, op, params, AiStatusEnum.FORBIDDEN.name(),
                AiErrorCode.FORBIDDEN.code(), AiErrorCode.FORBIDDEN.message(), List.of());
        throw AiErrorCode.FORBIDDEN.of();
    }

    private BizException translated(AiKeyPrincipal principal, String op, String params,
            BizException e) {
        if (e.getErrorCode() == SettleErrorCode.BIZ_RETURN_FORBIDDEN) {
            audit.record(principal, op, params, AiStatusEnum.FORBIDDEN.name(),
                    AiErrorCode.FORBIDDEN.code(), AiErrorCode.FORBIDDEN.message(), List.of());
            return AiErrorCode.FORBIDDEN.of();
        }
        String message = e.getMessage();
        audit.record(principal, op, params, AiStatusEnum.NEEDS_INPUT.name(),
                AiErrorCode.VALIDATION_FAILED.code(), message, List.of());
        return AiErrorCode.VALIDATION_FAILED.of(message);
    }

    private static AiResult<SettleBizReturnBatchView> batchEnvelope(SettleBizReturnBatchView view) {
        if (SettleBizReturnConstants.RESULT_ALL_SUCCESS.equals(view.result())) {
            return AiResult.ok(view);
        }
        if (SettleBizReturnConstants.RESULT_PARTIAL_SUCCESS.equals(view.result())) {
            return AiResult.of(AiStatusEnum.PARTIAL_SUCCESS, AiConstants.OK_CODE,
                    AiConstants.TEXT_PARTIAL, view, false);
        }
        return AiResult.of(AiStatusEnum.NEEDS_INPUT,
                AiErrorCode.SETTLE_RETURN_NEEDS_INPUT.code(),
                AiErrorCode.SETTLE_RETURN_NEEDS_INPUT.message(), view, false);
    }

    private static String rejectStatus(BizException e) {
        return e.getErrorCode() == AiErrorCode.IDEMPOTENCY_IN_PROGRESS
                ? AiStatusEnum.FAILED.name() : AiStatusEnum.NEEDS_INPUT.name();
    }

    private String json(AiResult<?> envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI 商务退回响应序列化失败", e);
        }
    }
}
