package com.jc.oa.ai.service;

import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.dto.ProjectForecastReadResult;
import com.jc.oa.accounting.dto.ProjectForecastRowView;
import com.jc.oa.accounting.service.ProjectForecastQueryService;
import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiOperatingConfirmRequest;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.mapping.AiOperatingMapping;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.web.BizException;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.SettleReconcileConstants;
import com.jc.oa.settle.dto.OperatingAnalysisReadResult;
import com.jc.oa.settle.dto.OperatingAnalysisRowView;
import com.jc.oa.settle.dto.OperatingBoardQuery;
import com.jc.oa.settle.dto.OperatingOverviewReadResult;
import com.jc.oa.settle.dto.OperatingProjectRowView;
import com.jc.oa.settle.dto.OperatingSummaryView;
import com.jc.oa.settle.dto.ReconcileLedgerDetailReadResult;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView;
import com.jc.oa.settle.service.SettleOperatingAnalysisQueryService;
import com.jc.oa.settle.service.SettleOperatingQueryService;
import com.jc.oa.settle.service.SettleReconcileDetailQueryService;
import java.util.List;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * AI 经营数据查询服务 (ticket 10): 复用 OA 经营总览/多维分析/全期预估/来源下钻同源服务与
 * ReadGate 读键收窄链 (含项目范围与字段脱敏), 保证金额口径与同一身份 OA 完全一致;
 * 每次进入按真实员工落专项审计, 越权尝试落 FORBIDDEN 审计。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AiOperatingService {

    private static final String PARAM_PROJECT = "project";

    private final SettleOperatingQueryService operatingQuery;
    private final SettleOperatingAnalysisQueryService analysisQuery;
    private final SettleReconcileDetailQueryService detailQuery;
    private final ProjectForecastQueryService forecastQuery;
    private final ReadGate gate;
    private final PointGate pointGate;
    private final AiOperatingValidator validator;
    private final AiAuditService audit;

    /** 经营总览项目行集 (同 GET /api/operatingOverview, 含核算状态筛选) */
    public AiResult<OperatingOverviewReadResult> overview(OperatingBoardQuery query) {
        AiKeyPrincipal principal = requirePrincipal();
        String op = AiConstants.OP_OPERATING_OVERVIEW;
        String params = paramsQuery(null, null, null, query);
        RoleView role = validator.requireQueryAccess(principal, op, params, query.project());
        List<OperatingProjectRowView> rows = query(principal, op, params,
                () -> operatingQuery.overview(query));
        OperatingOverviewReadResult out = gate.pageByProjectTabs(
                SettleOperatingConstants.KEY_OVERVIEW, rows, role, pointGate,
                OperatingOverviewReadResult::new);
        return finish(principal, op, params, out, out.rows());
    }

    /** 经营总览四段汇总 (同 GET /api/operatingSummary, 含核算状态筛选) */
    public AiResult<OperatingOverviewReadResult> summary(OperatingBoardQuery query) {
        AiKeyPrincipal principal = requirePrincipal();
        String op = AiConstants.OP_OPERATING_SUMMARY;
        String params = paramsQuery(null, null, null, query);
        RoleView role = validator.requireQueryAccess(principal, op, params, query.project());
        OperatingSummaryView row = query(principal, op, params,
                () -> operatingQuery.summary(query));
        OperatingOverviewReadResult out = gate.page(SettleOperatingConstants.KEY_OVERVIEW, row,
                role, OperatingOverviewReadResult::new);
        return finish(principal, op, params, out, out.rows());
    }

    /** 多维经营分析行集 (同 GET /api/operatingAnalysis, 含核算状态筛选) */
    public AiResult<OperatingAnalysisReadResult> analysis(String view, String dimension,
            String sort, OperatingBoardQuery query) {
        AiKeyPrincipal principal = requirePrincipal();
        String op = AiConstants.OP_OPERATING_ANALYSIS;
        String params = paramsQuery(view, dimension, sort, query);
        RoleView role = validator.requireQueryAccess(principal, op, params, query.project());
        List<OperatingAnalysisRowView> rows = query(principal, op, params,
                () -> analysisQuery.analysis(view, dimension, sort, query));
        OperatingAnalysisReadResult out = gate.page(SettleOperatingConstants.KEY_ANALYSIS, rows,
                role, OperatingAnalysisReadResult::new);
        return finish(principal, op, params, out, out.rows());
    }

    /** 项目全期预估与经营核算状态 (同 GET /api/projectForecast) */
    public AiResult<ProjectForecastReadResult> forecast(String project) {
        AiKeyPrincipal principal = requirePrincipal();
        String op = AiConstants.OP_OPERATING_FORECAST;
        String params = AiOperatingMapping.paramsOf(PARAM_PROJECT, project);
        RoleView role = validator.requireQueryAccess(principal, op, params, project);
        List<ProjectForecastRowView> rows = query(principal, op, params,
                () -> forecastQuery.rows(project));
        ProjectForecastReadResult out = gate.pageByProjectTabs(
                ProjectAccountingConstants.KEY_FORECAST, rows, role, pointGate,
                ProjectForecastReadResult::new);
        return finish(principal, op, params, out, out.rows());
    }

    /** 经营来源单据下钻 (同 GET /api/reconcileLedgerDetail) */
    public AiResult<ReconcileLedgerDetailReadResult> detail(String project, String month) {
        AiKeyPrincipal principal = requirePrincipal();
        String op = AiConstants.OP_OPERATING_DETAIL;
        String params = AiOperatingMapping.paramsOf(PARAM_PROJECT, project, "month", month);
        RoleView role = validator.requireQueryAccess(principal, op, params, project);
        List<ReconcileLedgerDetailView> rows = query(principal, op, params,
                () -> detailQuery.detail(project, month));
        ReconcileLedgerDetailReadResult out = gate.pageByProjectTabs(
                SettleReconcileConstants.KEY_LEDGER, rows, role, pointGate,
                ReconcileLedgerDetailReadResult::new);
        return finish(principal, op, params, out, out.rows());
    }

    /** 敏感金额确认护栏: 外部 Agent 不能代办, 一律拒绝并留审计 (须有权人员在 OA 正式确认) */
    public AiResult<Void> rejectConfirm(AiOperatingConfirmRequest req) {
        AiKeyPrincipal principal = requirePrincipal();
        throw validator.rejectSensitiveConfirm(principal, req);
    }

    private static String paramsQuery(String view, String dimension, String sort,
            OperatingBoardQuery q) {
        return AiOperatingMapping.paramsOf("view", view, "dimension", dimension,
                "periodType", q.periodType(), "month", q.month(), "from", q.from(), "to", q.to(),
                PARAM_PROJECT, q.project(), "customer", q.customer(), "industry", q.industry(),
                "owner", q.owner(), "supplier", q.supplier(), "payer", q.payer(), "asOf",
                q.asOf(), "accountingState", q.accountingState(), "sort", sort);
    }

    private static AiKeyPrincipal requirePrincipal() {
        AiKeyPrincipal principal = currentPrincipal();
        if (principal == null) throw AiErrorCode.UNAUTHORIZED.of();
        return principal;
    }

    private <T> T query(AiKeyPrincipal principal, String op, String params, Supplier<T> call) {
        try {
            return call.get();
        } catch (BizException e) {
            audit.record(principal, op, params, AiStatusEnum.NEEDS_INPUT.name(),
                    AiErrorCode.VALIDATION_FAILED.code(), e.getMessage(), List.of());
            throw AiErrorCode.VALIDATION_FAILED.of(e.getMessage());
        }
    }

    private <T> AiResult<T> finish(AiKeyPrincipal principal, String op, String params, T out,
            Object rows) {
        List<String> codes = AiOperatingMapping.projCodes(rows);
        if (rows == null) validator.rejectForbidden(principal, op, params, codes);
        audit.record(principal, op, params, AiStatusEnum.SUCCESS.name(), AiConstants.OK_CODE,
                null, codes);
        return AiResult.ok(out);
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
