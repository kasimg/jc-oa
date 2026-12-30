package com.jc.oa.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiProjectBatchRequest;
import com.jc.oa.ai.dto.AiProjectBatchView;
import com.jc.oa.ai.dto.AiProjectItemIssueView;
import com.jc.oa.ai.dto.AiProjectItemRequest;
import com.jc.oa.ai.dto.AiProjectItemView;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiProjectItemStatusEnum;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.mapping.AiProjectMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.web.BizException;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.dto.ProjectRowView;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * AI 项目批量创建服务: 点闸 (project.create) + 幂等占位/重放 + 逐项独立创建 + 响应快照 + 专项审计。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiProjectBatchService {

    private final AiProjectItemValidator validator;
    private final AiProjectCreateRunner runner;
    private final AiIdempotencyService idempotency;
    private final AiAuditService audit;
    private final PointGate gate;
    private final ObjectMapper objectMapper;

    /** 批量创建结果: body = 响应体原文串 (重放逐字节取首次快照), traceId = 信封快照 traceId */
    public record BatchResult(String body, String traceId) {
    }

    /** 批量创建: 首次落快照并审计; 重放逐字节取首次快照, 不再落审计, traceId 取快照 */
    public BatchResult batchCreate(String idemKey, AiProjectBatchRequest req) {
        AiKeyPrincipal principal = currentPrincipal();
        if (principal == null) throw AiErrorCode.UNAUTHORIZED.of();
        int total = req.items() == null ? 0 : req.items().size();
        if (!gate.holds(ProjectConstants.CREATE_POINT)) {
            forbidden(principal, total);
        }
        AiIdempotencyService.Claim claim = claimOf(idemKey, req, principal, total);
        if (claim.replayBody() != null) {
            return new BatchResult(claim.replayBody(), traceIdOf(claim.replayBody()));
        }
        List<AiProjectItemView> items = createItems(claim.id(), req);
        String body = finish(principal, claim.id(), items);
        return new BatchResult(body, traceIdOf(body));
    }

    /** 逐条处理; 未预期异常物理删未完成占位行后抛出, 同键可重试 */
    private List<AiProjectItemView> createItems(Long idemId, AiProjectBatchRequest req) {
        List<AiProjectItemView> items = new ArrayList<>();
        try {
            for (AiProjectItemRequest item : req.items()) {
                items.add(item == null ? AiProjectMapping.nullItem() : createItem(item));
            }
        } catch (RuntimeException e) {
            idempotency.release(idemId);
            throw e;
        }
        return items;
    }

    private String traceIdOf(String body) {
        try {
            return objectMapper.readTree(body).path("traceId").asText();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI 批量响应快照解析失败", e);
        }
    }

    private AiIdempotencyService.Claim claimOf(String idemKey, AiProjectBatchRequest req,
            AiKeyPrincipal principal, int total) {
        try {
            return idempotency.begin(idemKey, req, principal);
        } catch (BizException e) {
            audit.record(principal, AiConstants.OP_PROJECT_BATCH_CREATE,
                    AiProjectMapping.paramsTotal(total), rejectStatus(e),
                    e.getErrorCode().code(), e.getMessage(), List.of());
            throw e;
        }
    }

    private static String rejectStatus(BizException e) {
        return e.getErrorCode() == AiErrorCode.IDEMPOTENCY_IN_PROGRESS
                ? AiStatusEnum.FAILED.name() : AiStatusEnum.NEEDS_INPUT.name();
    }

    private String finish(AiKeyPrincipal principal, Long id, List<AiProjectItemView> items) {
        AiProjectBatchView view = AiProjectMapping.batchViewOf(items);
        AiResult<AiProjectBatchView> envelope = AiProjectMapping.batchEnvelope(view);
        String body = json(envelope);
        idempotency.complete(id, body);
        audit.record(principal, AiConstants.OP_PROJECT_BATCH_CREATE,
                AiProjectMapping.paramsTotal(view.total()), envelope.status().name(),
                envelope.code(), firstIssueMessage(items), createdCodes(items));
        return body;
    }

    private AiProjectItemView createItem(AiProjectItemRequest item) {
        List<AiProjectItemIssueView> issues = validator.validate(item);
        if (!issues.isEmpty()) {
            return AiProjectMapping.needsInputItem(item.sourceRef(), issues);
        }
        try {
            ProjectRowView row = runner.create(AiProjectMapping.requestOf(item,
                    OaTexts.trim(item.customerId())));
            return AiProjectMapping.createdItem(item.sourceRef(), row.id());
        } catch (BizException e) {
            log.debug("AI 项目批量创建业务拒: {}", e.getErrorCode().code());
            return runner.translate(item, e);
        } catch (RuntimeException e) {
            log.warn("AI 项目批量创建条目未预期异常", e);
            return AiProjectMapping.failedItem(item.sourceRef(),
                    AiErrorCode.SYSTEM_ERROR.message());
        }
    }

    private void forbidden(AiKeyPrincipal principal, int total) {
        audit.record(principal, AiConstants.OP_PROJECT_BATCH_CREATE,
                AiProjectMapping.paramsTotal(total), AiStatusEnum.FORBIDDEN.name(),
                AiErrorCode.FORBIDDEN.code(), AiErrorCode.FORBIDDEN.message(), List.of());
        throw AiErrorCode.FORBIDDEN.of();
    }

    private String json(AiResult<AiProjectBatchView> envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI 批量响应序列化失败", e);
        }
    }

    private static List<String> createdCodes(List<AiProjectItemView> items) {
        return items.stream()
                .filter(item -> item.status() == AiProjectItemStatusEnum.CREATED)
                .map(AiProjectItemView::projectCode)
                .toList();
    }

    private static String firstIssueMessage(List<AiProjectItemView> items) {
        return items.stream()
                .flatMap(item -> item.issues().stream())
                .map(AiProjectItemIssueView::message)
                .filter(OaTexts::hasText)
                .findFirst()
                .orElse(null);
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
