package com.jc.oa.ai.service;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiProjectResolveItemView;
import com.jc.oa.ai.dto.AiProjectResolveRequest;
import com.jc.oa.ai.dto.AiProjectResolveView;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.mapping.AiSettleMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.ai.security.AiPrincipalHolder;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.service.ProjectAiLookupQuery;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** AI 项目检索服务: 按项目名/编号检索当前员工可见存续项目, 过 projects 读键收窄与字段脱敏。 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AiProjectResolveService {

    private final ProjectAiLookupQuery lookup;
    private final ReadGate gate;
    private final RoleViewSource roles;
    private final AiAuditService audit;
    private final AiSettleGuard guard;

    /** 检索: SUCCESS 返回匹配项目 (可为空); 读键整键不发 → 403 AI-0008 */
    public AiResult<AiProjectResolveView> resolve(AiProjectResolveRequest req) {
        AiKeyPrincipal principal = AiPrincipalHolder.current();
        if (principal == null) throw AiErrorCode.UNAUTHORIZED.of();
        String params = AiSettleMapping.paramsResolve(req);
        RoleView role = roles.current();
        AiProjectResolveView view = gate.page(BootstrapKeys.PROJECTS, lookup.rows(), role,
                (rows, hidden) -> rows == null ? null
                        : viewOf((List<ProjectRowView>) rows, hidden, req, role));
        guard.requireReadable(principal, AiConstants.OP_PROJECT_RESOLVE, params, view);
        List<String> codes = view.items().stream()
                .map(AiProjectResolveItemView::projectCode).toList();
        audit.record(principal, AiConstants.OP_PROJECT_RESOLVE, params,
                AiStatusEnum.SUCCESS.name(), AiConstants.OK_CODE, null, codes);
        return AiResult.ok(view);
    }

    @SuppressWarnings("unchecked")
    private static AiProjectResolveView viewOf(List<ProjectRowView> rows,
            java.util.Map<String, List<String>> hidden, AiProjectResolveRequest req,
            RoleView role) {
        List<AiProjectResolveItemView> items = rows.stream()
                .filter(row -> matches(row, req, role))
                .map(AiProjectResolveService::itemOf)
                .toList();
        return new AiProjectResolveView(items.size(), items, hidden);
    }

    private static boolean matches(ProjectRowView row, AiProjectResolveRequest req, RoleView role) {
        if (req == null) {
            return true;
        }
        String code = OaTexts.trim(req.code());
        if (OaTexts.hasText(code) && !code.equals(row.id())) {
            return false;
        }
        String keyword = OaTexts.trim(req.keyword());
        if (OaTexts.hasText(keyword) && !row.name().contains(keyword)
                && !row.id().contains(keyword)) {
            return false;
        }
        if (!Boolean.TRUE.equals(req.onlyMyBiz())) {
            return true;
        }
        String me = OaTexts.trim(role.nickname());
        boolean owner = row.bizOwners() != null && row.bizOwners().contains(me);
        return OaTexts.hasText(me) && (owner || me.equals(row.bizOwner()));
    }

    private static AiProjectResolveItemView itemOf(ProjectRowView row) {
        return new AiProjectResolveItemView(row.id(), row.name(), row.customerName(),
                row.customerShort(), row.bizOwners() == null ? List.of() : row.bizOwners(),
                row.state());
    }
}
