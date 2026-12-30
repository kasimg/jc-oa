package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.payroll.dto.BasePerfRuleDeleteRequest;
import com.jc.oa.hros.payroll.dto.BasePerfRuleSaveRequest;
import com.jc.oa.hros.payroll.dto.BasePerfRuleView;
import com.jc.oa.hros.payroll.entity.BasePerfRuleEntity;
import com.jc.oa.hros.payroll.entity.BasePerfRuleLogEntity;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.BasePerfRuleLogMapper;
import com.jc.oa.hros.payroll.mapper.BasePerfRuleMapper;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.PricingDetailRow;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地项目绩效规则写服务 (V465 ticket 08):
 * 按「基地 × 执行计价明细」维护唯一当前规则，不设生效月份或月中分段；
 * 每次新建/修改/删除均写入 append-only 变更日志 base_perf_rule_log。
 */
@Service
@RequiredArgsConstructor
public class BasePerfRuleWriteService {

    private static final int QTY_SCALE = 2;
    private static final int PRICE_SCALE = 8;

    private final BasePerfRuleMapper ruleMapper;
    private final BasePerfRuleLogMapper ruleLogMapper;
    private final PayrollBasePerfRefMapper perfRefMapper;
    private final BasePerfRuleValidator validator;
    private final PayrollFactory factory;

    @Transactional
    public BasePerfRuleView save(long baseId, BasePerfRuleSaveRequest req) {
        validator.checkParams(req);
        String cycleType = validator.requireValidCycle(req.cycleType());
        BigDecimal floorQty = req.floorQty().setScale(QTY_SCALE, RoundingMode.HALF_UP);
        BigDecimal basePerf = OaMoneyUtils.cents(req.basePerf());
        BigDecimal overUnitPrice = req.overUnitPrice().setScale(PRICE_SCALE, RoundingMode.HALF_UP);
        String reason = OaTexts.trim(req.reason());
        String actorName = ActorUtils.nicknameOrSystem();

        BasePerfRuleEntity existing = req.id() == null || req.id().isBlank() ? null
                : validator.requireOwnedRule(baseId, factory.requireId(req.id()));
        validator.checkDetailAccessible(baseId, req.pricingDetailId(), existing);

        if (existing == null) {
            return createRule(baseId, req.pricingDetailId(), cycleType, floorQty, basePerf,
                    overUnitPrice, reason, actorName);
        }
        return updateRule(baseId, existing, req.pricingDetailId(), cycleType, floorQty, basePerf,
                overUnitPrice, reason, actorName);
    }

    @Transactional
    public void delete(long baseId, BasePerfRuleDeleteRequest req) {
        long id = factory.requireId(req.id());
        BasePerfRuleEntity existing = validator.requireOwnedRule(baseId, id);
        ruleMapper.deleteById(existing.getId());
        BasePerfRuleLogEntity log = new BasePerfRuleLogEntity();
        log.setRuleId(existing.getId());
        log.setBaseId(baseId);
        log.setPricingDetailId(existing.getPricingDetailId());
        log.setAction(BasePerfRuleValidator.ACTION_DELETE);
        log.setVersionBefore(existing.getVersion());
        log.setVersionAfter(null);
        copyBefore(log, existing);
        log.setReason(OaTexts.trim(req.reason()));
        log.setOperatorId(ActorUtils.idOrNull());
        log.setOperatorName(ActorUtils.nicknameOrSystem());
        ruleLogMapper.insert(log);
    }

    private BasePerfRuleView createRule(long baseId, long pricingDetailId, String cycleType,
            BigDecimal floorQty, BigDecimal basePerf, BigDecimal overUnitPrice,
            String reason, String actorName) {
        validator.checkUniqueForCreate(baseId, pricingDetailId);
        BasePerfRuleEntity entity = new BasePerfRuleEntity();
        entity.setBaseId(baseId);
        entity.setPricingDetailId(pricingDetailId);
        entity.setCycleType(cycleType);
        entity.setFloorQty(floorQty);
        entity.setBasePerf(basePerf);
        entity.setOverUnitPrice(overUnitPrice);
        entity.setVersion(1);
        entity.setUpdatedByName(actorName);
        ruleMapper.insert(entity);

        BasePerfRuleLogEntity log = new BasePerfRuleLogEntity();
        log.setRuleId(entity.getId());
        log.setBaseId(baseId);
        log.setPricingDetailId(pricingDetailId);
        log.setAction(BasePerfRuleValidator.ACTION_CREATE);
        log.setVersionBefore(null);
        log.setVersionAfter(1);
        copyAfter(log, entity);
        log.setReason(reason);
        log.setOperatorId(ActorUtils.idOrNull());
        log.setOperatorName(actorName);
        ruleLogMapper.insert(log);
        return toView(entity, baseId);
    }

    private BasePerfRuleView updateRule(long baseId, BasePerfRuleEntity existing, long pricingDetailId,
            String cycleType, BigDecimal floorQty, BigDecimal basePerf, BigDecimal overUnitPrice,
            String reason, String actorName) {
        validator.checkUniqueForUpdate(baseId, pricingDetailId, existing.getId());
        BasePerfRuleLogEntity log = new BasePerfRuleLogEntity();
        log.setRuleId(existing.getId());
        log.setBaseId(baseId);
        log.setPricingDetailId(pricingDetailId);
        log.setAction(BasePerfRuleValidator.ACTION_UPDATE);
        log.setVersionBefore(existing.getVersion());
        copyBefore(log, existing);

        int nextVer = (existing.getVersion() == null ? 0 : existing.getVersion()) + 1;
        existing.setPricingDetailId(pricingDetailId);
        existing.setCycleType(cycleType);
        existing.setFloorQty(floorQty);
        existing.setBasePerf(basePerf);
        existing.setOverUnitPrice(overUnitPrice);
        existing.setVersion(nextVer);
        existing.setUpdatedByName(actorName);
        ruleMapper.updateById(existing);

        log.setVersionAfter(nextVer);
        copyAfter(log, existing);
        log.setReason(reason);
        log.setOperatorId(ActorUtils.idOrNull());
        log.setOperatorName(actorName);
        ruleLogMapper.insert(log);
        return toView(existing, baseId);
    }

    private BasePerfRuleView toView(BasePerfRuleEntity rule, long baseId) {
        PricingDetailRow detail = perfRefMapper.findPricingDetail(rule.getPricingDetailId());
        boolean mounted = perfRefMapper.findMountedId(baseId, rule.getPricingDetailId()) != null;
        return BasePerfRuleQueryService.buildRuleView(detail, rule, mounted);
    }

    private static void copyBefore(BasePerfRuleLogEntity log, BasePerfRuleEntity e) {
        log.setBeforeCycleType(e.getCycleType());
        log.setBeforeFloorQty(e.getFloorQty());
        log.setBeforeBasePerf(e.getBasePerf());
        log.setBeforeOverUnitPrice(e.getOverUnitPrice());
    }

    private static void copyAfter(BasePerfRuleLogEntity log, BasePerfRuleEntity e) {
        log.setAfterCycleType(e.getCycleType());
        log.setAfterFloorQty(e.getFloorQty());
        log.setAfterBasePerf(e.getBasePerf());
        log.setAfterOverUnitPrice(e.getOverUnitPrice());
        if (e.getUpdatedAt() == null) {
            e.setUpdatedAt(OaTime.now());
        }
    }
}
