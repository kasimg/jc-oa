package com.jc.oa.ai.service;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.mapping.AiSettleMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.ai.security.AiPrincipalHolder;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.dto.SettleAiApplyListView;
import com.jc.oa.settle.dto.SettleAiApplyRowView;
import com.jc.oa.settle.service.SettleAiQueryService;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** AI 结算申请筛选查询: 复用结算申请读源并经 settleApplies 读键收窄与字段脱敏。 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AiSettleApplyQueryService {

    private final SettleAiQueryService settleQuery;
    private final ReadGate gate;
    private final RoleViewSource roles;
    private final AiAuditService audit;
    private final AiSettleGuard guard;

    /** 筛选查询: 项目编号/周期/供应商/状态集合/批次/仅我负责的商务项目 */
    public AiResult<SettleAiApplyListView> search(String project, String period, String supplier,
            String status, String batch, boolean onlyMyBiz) {
        AiKeyPrincipal principal = AiPrincipalHolder.current();
        if (principal == null) throw AiErrorCode.UNAUTHORIZED.of();
        String params = AiSettleMapping.paramsApplySearch(project, period, supplier, status,
                batch, onlyMyBiz);
        RoleView role = roles.current();
        List<SettleAiApplyRowView> candidates = settleQuery.search(project, period, supplier, status,
                batch, onlyMyBiz);
        SettleAiApplyListView view = gate.page(BootstrapKeys.SETTLE_APPLIES, candidates, role,
                (rows, hidden) -> rows == null ? null
                        : listOf((List<SettleAiApplyRowView>) rows, hidden));
        guard.requireReadable(principal, AiConstants.OP_SETTLE_APPLIES, params, view);
        List<String> codes = view.rows().stream().map(SettleAiApplyRowView::code).toList();
        audit.record(principal, AiConstants.OP_SETTLE_APPLIES, params,
                AiStatusEnum.SUCCESS.name(), AiConstants.OK_CODE, null, codes);
        return AiResult.ok(view);
    }

    @SuppressWarnings("unchecked")
    private static SettleAiApplyListView listOf(List<SettleAiApplyRowView> rows,
            Map<String, List<String>> hidden) {
        return new SettleAiApplyListView(rows.size(), rows, hidden);
    }
}
