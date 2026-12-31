package com.jc.oa.ai.service;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiOperatingConfirmRequest;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.mapping.AiOperatingMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.BizException;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * AI 经营查询权限校验 (ticket 10): 实时读取当前账号项目页签权限点与可见项目集;
 * 供应商、无关联员工或显式查询不可见项目 → 记越权审计并抛 AI-0008。
 */
@Component
@RequiredArgsConstructor
public class AiOperatingValidator {

    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final ProjectRowsSource projectRows;
    private final AiAuditService audit;

    /** 实时权限校验通过返回当前角色; 越权/供应商/无关员工抛 AI-0008 且留审计 */
    public RoleView requireQueryAccess(AiKeyPrincipal principal, String operation,
            String paramsJson, String projectFilter) {
        RoleView role = roles.current();
        if (queryDenied(role, projectFilter)) {
            rejectForbidden(principal, operation, paramsJson, codesOf(projectFilter));
        }
        return role;
    }

    /** 越权/整键不发拦截: 记 FORBIDDEN 审计并抛 AI-0008 */
    public void rejectForbidden(AiKeyPrincipal principal, String operation, String paramsJson,
            List<String> bizCodes) {
        audit.record(principal, operation, paramsJson, AiStatusEnum.FORBIDDEN.name(),
                AiErrorCode.FORBIDDEN.code(), AiErrorCode.FORBIDDEN.message(), bizCodes);
        throw AiErrorCode.FORBIDDEN.of();
    }

    /** 敏感金额确认护栏: 外部 Agent 一律拒绝, 记 FORBIDDEN 审计并返回 AI-0018 异常 */
    public BizException rejectSensitiveConfirm(AiKeyPrincipal principal,
            AiOperatingConfirmRequest req) {
        String action = req == null ? "" : OaTexts.trim(req.action());
        String project = req == null ? "" : OaTexts.trim(req.project());
        String month = req == null ? "" : OaTexts.trim(req.month());
        String amount = req != null && OaTexts.hasText(req.amount()) ? "true" : "";
        String params = AiOperatingMapping.paramsOf("action", action, "project", project,
                "month", month, "amountProvided", amount);
        audit.record(principal, AiConstants.OP_OPERATING_CONFIRM, params,
                AiStatusEnum.FORBIDDEN.name(), AiErrorCode.SENSITIVE_CONFIRM_REQUIRED.code(),
                AiErrorCode.SENSITIVE_CONFIRM_REQUIRED.message(), codesOf(project));
        return AiErrorCode.SENSITIVE_CONFIRM_REQUIRED.of();
    }

    private boolean queryDenied(RoleView role, String projectFilter) {
        if (role == null || role.supplierSession()) {
            return true;
        }
        Set<String> held = pointGate.heldPoints(ProjectTabScopeRules.ALL_POINTS);
        if (ProjectTabScopeRules.hasAll(held)) {
            return false;
        }
        Set<String> visible = ProjectTabScopeRules.visibleProjectIds(projectRows.projectRows(),
                role.nickname(), held);
        if (visible.isEmpty()) {
            return true;
        }
        return OaTexts.hasText(projectFilter) && !visible.contains(projectFilter.trim());
    }

    private static List<String> codesOf(String projectFilter) {
        return OaTexts.hasText(projectFilter) ? List.of(projectFilter.trim()) : List.of();
    }
}
