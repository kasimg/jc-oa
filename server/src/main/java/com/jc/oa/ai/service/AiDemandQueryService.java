package com.jc.oa.ai.service;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.mapping.AiDemandMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.dto.DemandDetailReadResult;
import com.jc.oa.demand.dto.DemandDetailView;
import com.jc.oa.demand.service.DemandAiLookupQuery;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * AI 需求进度跟踪服务: 按需求单号取详情 (提交人/受理人/管理员可见), 过 ReadGate demandDetail
 * 读键收窄链; 不可见/不存在统一 AI-0017, 每次进入落专项审计 (含越权尝试)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AiDemandQueryService {

    private final DemandAiLookupQuery lookup;
    private final ReadGate gate;
    private final RoleViewSource roles;
    private final AiAuditService audit;

    /** 跟踪本人/有权查看的需求: 返回列表/留言/处理记录/反馈壳; 不可见给 AI-0017 */
    public AiResult<DemandDetailReadResult> demandOf(String code) {
        AiKeyPrincipal principal = currentPrincipal();
        if (principal == null) throw AiErrorCode.UNAUTHORIZED.of();
        String key = OaTexts.trim(code);
        Optional<DemandDetailView> found = lookup.detailByCode(key);
        if (found.isEmpty()) {
            return notFound(principal, key);
        }
        DemandDetailReadResult out = gate.page(DemandConstants.READ_KEY_DETAIL,
                List.of(found.get()), roles.current(), DemandDetailReadResult::new);
        if (!(out.rows() instanceof List<?> rows) || rows.isEmpty()) {
            return notFound(principal, key);
        }
        audit.record(principal, AiConstants.OP_DEMAND_GET,
                AiDemandMapping.paramsDemandCode(key), AiStatusEnum.SUCCESS.name(),
                AiConstants.OK_CODE, null, List.of(OaTexts.text(found.get().code())));
        return AiResult.ok(out);
    }

    private AiResult<DemandDetailReadResult> notFound(AiKeyPrincipal principal, String key) {
        audit.record(principal, AiConstants.OP_DEMAND_GET,
                AiDemandMapping.paramsDemandCode(key), AiStatusEnum.NEEDS_INPUT.name(),
                AiErrorCode.DEMAND_NOT_FOUND.code(), AiErrorCode.DEMAND_NOT_FOUND.message(),
                List.of());
        throw AiErrorCode.DEMAND_NOT_FOUND.of();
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
