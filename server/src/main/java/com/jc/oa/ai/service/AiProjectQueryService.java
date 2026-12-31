package com.jc.oa.ai.service;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.mapping.AiProjectMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.BizException;
import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.dto.ProjectsReadResult;
import com.jc.oa.project.service.ProjectAiLookupQuery;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * AI 项目核验服务: 按项目编号取聚合行后按 ProjectTabScopeRules 与 ReadGate projects 读键收窄链校验,
 * 不可见/不存在统一 AI-0011; 成功壳复用 ProjectsReadResult (脱敏走既有 @Masked/@JsonFilter 链), 每次进入落专项审计。
 */
@Slf4j
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AiProjectQueryService {

    private final ProjectAiLookupQuery lookup;
    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final AiAuditService audit;

    /** 核验单项目: 可见 → SUCCESS + 单行壳; 不可见/不存在 → NEEDS_INPUT AI-0011 (均记审计) */
    public AiResult<ProjectsReadResult> projectOf(String code) {
        AiKeyPrincipal principal = currentPrincipal();
        if (principal == null) throw AiErrorCode.UNAUTHORIZED.of();
        Optional<ProjectsReadResult> found = visibleResultOf(code);
        if (found.isEmpty()) {
            return projectNotFound(principal, code);
        }
        audit.record(principal, AiConstants.OP_PROJECT_GET,
                AiProjectMapping.paramsProjectCode(code), AiStatusEnum.SUCCESS.name(),
                AiConstants.OK_CODE, null, List.of(code));
        return AiResult.ok(found.get());
    }

    private AiResult<ProjectsReadResult> projectNotFound(AiKeyPrincipal principal, String code) {
        audit.record(principal, AiConstants.OP_PROJECT_GET,
                AiProjectMapping.paramsProjectCode(code), AiStatusEnum.NEEDS_INPUT.name(),
                AiErrorCode.PROJECT_NOT_FOUND.code(), AiConstants.TEXT_PROJECT_NOT_FOUND,
                List.of());
        throw AiErrorCode.PROJECT_NOT_FOUND.of();
    }

    private Optional<ProjectsReadResult> visibleResultOf(String code) {
        RoleView role = roles.current();
        Set<String> held = pointGate.heldPoints(ProjectTabScopeRules.ALL_POINTS);
        List<ProjectRowView> rows = findRow(code)
                .filter(row -> role.supplierSession() || ProjectTabScopeRules.matchesRow(row, role.nickname(), held))
                .map(List::of)
                .orElse(List.of());
        ProjectsReadResult out = gate.page(BootstrapKeys.PROJECTS, rows, role,
                ProjectsReadResult::new);
        return out.rows() instanceof List<?> narrowed && !narrowed.isEmpty()
                ? Optional.of(out) : Optional.empty();
    }

    private Optional<ProjectRowView> findRow(String code) {
        try {
            return Optional.ofNullable(lookup.rowOfCode(code));
        } catch (BizException e) {
            log.debug("AI 项目核验查无项目: code={}, err={}", code, e.getErrorCode().code());
            return Optional.empty();
        }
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
