package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollBasePerfErrorCode;
import com.jc.oa.hros.payroll.dto.BasePerfRuleSaveRequest;
import com.jc.oa.hros.payroll.entity.BasePayrollPerfSnapshotEntity;
import com.jc.oa.hros.payroll.entity.BasePerfRuleEntity;
import com.jc.oa.hros.payroll.mapper.BasePerfRuleMapper;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper;
import java.math.BigDecimal;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地项目绩效规则校验器 (V465 ticket 08).
 */
@Component
@RequiredArgsConstructor
public class BasePerfRuleValidator {

    public static final String CYCLE_DAILY = "DAILY";
    public static final String CYCLE_MONTHLY = "MONTHLY";
    public static final String ACTION_CREATE = "CREATE";
    public static final String ACTION_UPDATE = "UPDATE";
    public static final String ACTION_DELETE = "DELETE";

    private static final Set<String> VALID_CYCLES = Set.of(CYCLE_DAILY, CYCLE_MONTHLY);
    private static final BigDecimal FLOOR_MAX = new BigDecimal("9999999999.99");
    private static final BigDecimal PERF_MAX = new BigDecimal("99999999.99");
    private static final BigDecimal PRICE_MAX = new BigDecimal("99999999999.99999999");

    private final BasePerfRuleMapper ruleMapper;
    private final PayrollBasePerfRefMapper perfRefMapper;

    public String requireValidCycle(String raw) {
        String cycle = OaTexts.trim(raw);
        if (!VALID_CYCLES.contains(cycle)) {
            throw PayrollBasePerfErrorCode.PERF_RULE_CYCLE_INVALID.of();
        }
        return cycle;
    }

    public void checkParams(BasePerfRuleSaveRequest req) {
        requireValidCycle(req.cycleType());
        if (isInvalidRange(req.floorQty(), FLOOR_MAX)
                || isInvalidRange(req.basePerf(), PERF_MAX)
                || isInvalidRange(req.overUnitPrice(), PRICE_MAX)) {
            throw PayrollBasePerfErrorCode.PERF_RULE_PARAM_INVALID.of();
        }
    }

    public void checkDetailAccessible(long baseId, long pricingDetailId, BasePerfRuleEntity existingById) {
        PayrollBasePerfRefMapper.PricingDetailRow detail = perfRefMapper.findPricingDetail(pricingDetailId);
        if (detail == null) {
            throw PayrollBasePerfErrorCode.PERF_RULE_DETAIL_INVALID.of();
        }
        if (existingById != null && existingById.getPricingDetailId().equals(pricingDetailId)) {
            return;
        }
        boolean mounted = perfRefMapper.findMountedId(baseId, pricingDetailId) != null;
        boolean usedInTask = perfRefMapper.findBaseTaskIdByDetail(baseId, pricingDetailId) != null;
        if (!mounted && !usedInTask) {
            throw PayrollBasePerfErrorCode.PERF_RULE_DETAIL_INVALID.of();
        }
    }

    public BasePerfRuleEntity requireOwnedRule(long baseId, long id) {
        BasePerfRuleEntity entity = ruleMapper.selectById(id);
        if (entity == null || !Long.valueOf(baseId).equals(entity.getBaseId())) {
            throw PayrollBasePerfErrorCode.PERF_RULE_NOT_FOUND.of();
        }
        return entity;
    }

    public void checkUniqueForCreate(long baseId, long pricingDetailId) {
        BasePerfRuleEntity dup = findByBaseAndDetail(baseId, pricingDetailId);
        if (dup != null) {
            throw PayrollBasePerfErrorCode.PERF_RULE_DUPLICATE.of();
        }
    }

    public void checkUniqueForUpdate(long baseId, long pricingDetailId, long selfId) {
        BasePerfRuleEntity dup = findByBaseAndDetail(baseId, pricingDetailId);
        if (dup != null && !dup.getId().equals(selfId)) {
            throw PayrollBasePerfErrorCode.PERF_RULE_DUPLICATE.of();
        }
    }

    public BasePayrollPerfSnapshotEntity requireSnapshot(BasePayrollPerfSnapshotEntity entity,
            Long groupId, Integer year, Integer month) {
        if (groupId == null || year == null || month == null || entity == null) {
            throw PayrollBasePerfErrorCode.PERF_SNAPSHOT_NOT_FOUND.of();
        }
        return entity;
    }

    private BasePerfRuleEntity findByBaseAndDetail(long baseId, long pricingDetailId) {
        return ruleMapper.selectOne(Wrappers.<BasePerfRuleEntity>lambdaQuery()
                .eq(BasePerfRuleEntity::getBaseId, baseId)
                .eq(BasePerfRuleEntity::getPricingDetailId, pricingDetailId)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    private static boolean isInvalidRange(BigDecimal val, BigDecimal max) {
        return val == null || val.signum() < 0 || val.compareTo(max) > 0;
    }
}
