package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.dto.BasePortalPerfRuleBatchRequest;
import com.jc.oa.baseoperating.dto.BasePortalPerfRuleBatchRequest.RuleDraft;
import com.jc.oa.hros.payroll.dto.BasePerfRuleSaveRequest;
import com.jc.oa.hros.payroll.dto.BasePerfRuleView;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.service.PayrollBaseOperatingQuery;
import com.jc.oa.hros.payroll.service.PayrollBaseOperatingWriteService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户绩效规则批量维护服务（07 号工单 / ADR 0031）：
 * - 复用现有 base_perf_rule（基地 × 执行计价明细）；
 * - 零产量不计绩效；有产量 = 基础绩效 + max(0, qty - floorQty) * overUnitPrice；
 * - 保存后仅标记重算未封账月份，已封账历史月份只读保留。
 */
@Service
@RequiredArgsConstructor
public class BasePortalPerfRuleWriteService {

    public record BatchSaveResult(int savedCount, String recalculatedMonth) {
    }

    private final BaseAccessScopeService scopeService;
    private final BasePortalContextService contextService;
    private final PayrollBaseOperatingQuery payrollQuery;
    private final PayrollBaseOperatingWriteService payrollWrite;
    private final BasePortalMonthFreezeGuard freezeGuard;

    @Transactional(readOnly = true)
    public List<BasePerfRuleView> listRules(Long baseId) {
        long verified = requirePayrollManagerBase(baseId);
        return payrollQuery.perfRules(
                BaseOperatingConstants.READ_KEY_PORTAL_PERF_RULES,
                verified,
                new PayrollTableQueryParams(null, null, null, null, null, null, null, null, null, null));
    }

    @Transactional(rollbackFor = Exception.class)
    public BatchSaveResult batchSave(BasePortalPerfRuleBatchRequest req) {
        long baseId = requirePayrollManagerBase(req.baseId());
        for (RuleDraft d : req.items()) {
            validateDraft(d);
        }
        int saved = 0;
        for (RuleDraft d : req.items()) {
            BasePerfRuleSaveRequest saveReq = new BasePerfRuleSaveRequest(
                    null,
                    d.pricingDetailId(),
                    d.cycleType().trim().toUpperCase(),
                    d.floorQty(),
                    d.basePerf(),
                    d.overUnitPrice(),
                    d.reason());
            payrollWrite.savePerfRule(baseId, saveReq);
            saved++;
        }

        String recalcMonth = "";
        if (req.ym() != null && !req.ym().isBlank()) {
            YearMonth ym = parseYearMonth(req.ym());
            // 仅未封账月份允许重算；已封账历史月份保持只读快照不覆盖
            if (!freezeGuard.isMonthFrozen(baseId, ym)) {
                recalcMonth = ym.toString();
            }
        }
        return new BatchSaveResult(saved, recalcMonth);
    }

    /** 纯函数：零产量不计绩效，有产量计基础绩效 + 超保底超额单价 */
    public static BigDecimal calcPerfAmount(BigDecimal yieldQty, BigDecimal floorQty,
            BigDecimal basePerf, BigDecimal overUnitPrice) {
        if (yieldQty == null || yieldQty.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal safeFloor = floorQty == null ? BigDecimal.ZERO : floorQty.max(BigDecimal.ZERO);
        BigDecimal safeBase = basePerf == null ? BigDecimal.ZERO : basePerf.max(BigDecimal.ZERO);
        BigDecimal safeOverPrice = overUnitPrice == null ? BigDecimal.ZERO : overUnitPrice.max(BigDecimal.ZERO);
        BigDecimal overQty = yieldQty.subtract(safeFloor).max(BigDecimal.ZERO);
        return safeBase.add(overQty.multiply(safeOverPrice)).setScale(2, RoundingMode.HALF_UP);
    }

    /** 纯函数校验绩效规则参数 */
    public static void validateDraft(RuleDraft draft) {
        if (draft == null || draft.pricingDetailId() == null) {
            throw BaseOperatingErrorCode.PORTAL_PERF_RULE_INVALID.of();
        }
        String cycle = draft.cycleType() == null ? "" : draft.cycleType().trim().toUpperCase();
        if (!"DAILY".equals(cycle) && !"MONTHLY".equals(cycle)) {
            throw BaseOperatingErrorCode.PORTAL_PERF_RULE_INVALID.of();
        }
        if (draft.floorQty() == null || draft.floorQty().compareTo(BigDecimal.ZERO) < 0
                || draft.basePerf() == null || draft.basePerf().compareTo(BigDecimal.ZERO) < 0
                || draft.overUnitPrice() == null || draft.overUnitPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw BaseOperatingErrorCode.PORTAL_PERF_RULE_INVALID.of();
        }
    }

    private long requirePayrollManagerBase(Long baseId) {
        long verified = scopeService.requireBaseAccess(baseId);
        String role = contextService.context(verified).portalRole();
        if (!BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER.equals(role)
                && !BaseOperatingConstants.PORTAL_ROLE_HQ_MULTI.equals(role)) {
            throw BaseOperatingErrorCode.PORTAL_PAYROLL_FORBIDDEN.of();
        }
        return verified;
    }

    private static YearMonth parseYearMonth(String ym) {
        try {
            return YearMonth.parse(ym);
        } catch (Exception ex) {
            throw BaseOperatingErrorCode.TASK_YM_INVALID.of();
        }
    }
}
