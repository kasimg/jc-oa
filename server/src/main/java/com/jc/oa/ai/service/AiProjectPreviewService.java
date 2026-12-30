package com.jc.oa.ai.service;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiProjectBatchRequest;
import com.jc.oa.ai.dto.AiProjectItemIssueView;
import com.jc.oa.ai.dto.AiProjectItemRequest;
import com.jc.oa.ai.dto.AiProjectItemView;
import com.jc.oa.ai.dto.AiProjectPreviewView;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.mapping.AiProjectMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.web.BizException;
import com.jc.oa.project.ProjectConstants;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * AI 项目预检服务: 点闸 (project.create) + 逐项补缺校验 + REQUIRES_NEW 回滚预检 + 专项审计。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiProjectPreviewService {

    private final AiProjectItemValidator validator;
    private final AiProjectCreateRunner runner;
    private final AiAuditService audit;
    private final PointGate gate;

    /** 预检不落库: 全就绪 SUCCESS/OK, 任一待补 AI-0010, 失败 AI-0004 (均保留 data) */
    public AiResult<AiProjectPreviewView> preview(AiProjectBatchRequest req) {
        AiKeyPrincipal principal = currentPrincipal();
        if (principal == null) throw AiErrorCode.UNAUTHORIZED.of();
        int total = req.items() == null ? 0 : req.items().size();
        if (!gate.holds(ProjectConstants.CREATE_POINT)) {
            forbidden(principal, total);
        }
        List<AiProjectItemView> items = new ArrayList<>();
        for (AiProjectItemRequest item : req.items()) {
            items.add(item == null ? AiProjectMapping.nullItem() : previewItem(item));
        }
        AiProjectPreviewView view = AiProjectMapping.previewViewOf(items);
        AiResult<AiProjectPreviewView> envelope = AiProjectMapping.previewEnvelope(view);
        audit.record(principal, AiConstants.OP_PROJECT_PREVIEW,
                AiProjectMapping.paramsTotal(view.total()), envelope.status().name(),
                envelope.code(), firstIssueMessage(items), List.of());
        return envelope;
    }

    private void forbidden(AiKeyPrincipal principal, int total) {
        audit.record(principal, AiConstants.OP_PROJECT_PREVIEW,
                AiProjectMapping.paramsTotal(total), AiStatusEnum.FORBIDDEN.name(),
                AiErrorCode.FORBIDDEN.code(), AiErrorCode.FORBIDDEN.message(), List.of());
        throw AiErrorCode.FORBIDDEN.of();
    }

    private AiProjectItemView previewItem(AiProjectItemRequest item) {
        List<AiProjectItemIssueView> issues = validator.validate(item);
        if (!issues.isEmpty()) {
            return AiProjectMapping.needsInputItem(item.sourceRef(), issues);
        }
        try {
            runner.preview(AiProjectMapping.requestOf(item, OaTexts.trim(item.customerId())));
            return AiProjectMapping.readyItem(item.sourceRef());
        } catch (BizException e) {
            log.debug("AI 项目预检业务拒: {}", e.getErrorCode().code());
            return runner.translate(item, e);
        } catch (RuntimeException e) {
            log.warn("AI 项目预检条目未预期异常", e);
            return AiProjectMapping.failedItem(item.sourceRef(),
                    AiErrorCode.SYSTEM_ERROR.message());
        }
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
