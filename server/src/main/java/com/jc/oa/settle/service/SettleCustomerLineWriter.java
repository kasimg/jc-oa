package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.MoneyCalcBasisView;
import com.jc.oa.settle.dto.SettleCustomerSaveRequest;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.factory.SettleCustomerFactory;
import com.jc.oa.settle.mapper.SettleCustomerLineMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户结算明细行读写单点 (ticket 08): 同一客户计价项可多条独立明细, 行 id 标识身份;
 * 原行按 id 原位更新 (保留行身份与计价条件快照), 新行插入, 未提交旧行逻辑删;
 * 逐行用 OaMoneyUtils.settleLine 单次舍入后相加, 含税总额模式不读明细、不反推量价.
 */
@Transactional
@Component
@RequiredArgsConstructor
public class SettleCustomerLineWriter {

    private final SettleCustomerLineMapper lineMapper;
    private final SettleCustomerFactory factory;
    private final SettleCustomerValidator validator;
    private final SettleCustomerTemplateQuery templateQuery;

    public List<SettleCustomerLineEntity> linesOf(Long customerId) {
        return lineMapper.selectList(Wrappers.<SettleCustomerLineEntity>lambdaQuery()
                .eq(SettleCustomerLineEntity::getCustomerId, customerId)
                .orderByAsc(SettleCustomerLineEntity::getSortNo)
                .orderByAsc(SettleCustomerLineEntity::getId));
    }

    /**
     * 按录入方式生成快照草行: 含税总额模式不读明细行 (不反推量价); 明细模式只保存主动提交的行,
     * 未选计价项不自动补零行; 更正时允许补入本项目停用项 (新录入拒停用项).
     */
    public List<Draft> drafts(SettleProjectRefMapper.CustomerProjRef project,
            SettleCustomerSaveRequest req, String mode, List<SettleCustomerLineEntity> oldLines,
            boolean correction) {
        if (SettleCustomerPeriodMapping.isGross(mode)) {
            return List.of();
        }
        List<SettleCustomerTemplateQuery.Row> rows = templateQuery.allRows(project);
        Map<String, SettleCustomerTemplateQuery.Row> index = SettleCustomerTemplateQuery.index(rows);
        List<SettleCustomerValidator.LineSubmit> submits =
                validator.normalizeLines(index, req.lines(), oldLines, correction);
        return draftsOf(submits);
    }

    /** 明细模式最终合计: 逐行最终入账金额相加 */
    public BigDecimal totalOf(List<Draft> drafts) {
        BigDecimal total = BigDecimal.ZERO;
        for (Draft draft : drafts) {
            total = total.add(draft.finalAmount());
        }
        return validator.requireFinalTotal(total);
    }

    /** 差异快照: 新建/更正共用产出, 供原因必填判定与时间线 */
    public SettleCustomerPeriodDiffSupport.ChangeSet changeSet(SettleCustomerEntity existing,
            String month, SettleCustomerPeriodValidator.DateRange dates, String mode, BigDecimal total,
            List<SettleCustomerLineEntity> oldLines, List<Draft> drafts) {
        List<SettleCustomerPeriodDiffSupport.LineSnap> after = drafts.stream()
                .map(SettleCustomerLineWriter::snapOf).toList();
        SettleCustomerPeriodDiffSupport.HeadSnap headAfter = new SettleCustomerPeriodDiffSupport.HeadSnap(
                month, dates.startOn(), dates.endOn(), mode, total);
        if (existing == null) {
            return SettleCustomerPeriodDiffSupport.create(headAfter, after);
        }
        SettleCustomerPeriodDiffSupport.HeadSnap headBefore = new SettleCustomerPeriodDiffSupport.HeadSnap(
                existing.getPeriod(), existing.getStartOn(), existing.getEndOn(),
                SettleCustomerPeriodMapping.modeOf(existing.getSettlementMode()),
                existing.getAmountTotal());
        List<SettleCustomerPeriodDiffSupport.LineSnap> before = oldLines.stream()
                .map(SettleCustomerLineWriter::snapOf).toList();
        return SettleCustomerPeriodDiffSupport.diff(headBefore, headAfter, before, after);
    }

    /** 对账明细快照: 带行 id 的原位更新 (保留行身份/条件快照), 新行插入, 未提交旧行逻辑删 */
    public void syncLines(Long customerId, List<Draft> drafts,
            List<SettleCustomerLineEntity> oldLines) {
        Map<Long, SettleCustomerLineEntity> oldById = new LinkedHashMap<>();
        for (SettleCustomerLineEntity line : oldLines) {
            if (line.getId() != null) {
                oldById.put(line.getId(), line);
            }
        }
        Set<Long> kept = new LinkedHashSet<>();
        for (Draft draft : drafts) {
            if (draft.lineId() != null && oldById.containsKey(draft.lineId())) {
                updateLine(draft);
                kept.add(draft.lineId());
            } else {
                insertLine(customerId, draft);
            }
        }
        removeLines(customerId, oldLines, kept);
    }

    private void updateLine(Draft draft) {
        Long operator = ActorUtils.idOrNull();
        lineMapper.update(null, Wrappers.<SettleCustomerLineEntity>lambdaUpdate()
                .eq(SettleCustomerLineEntity::getId, draft.lineId())
                .set(SettleCustomerLineEntity::getPricingKey, draft.pricingKey())
                .set(SettleCustomerLineEntity::getArPrice, draft.ar())
                .set(SettleCustomerLineEntity::getQty, draft.qty())
                .set(SettleCustomerLineEntity::getAmount, draft.amount())
                .set(SettleCustomerLineEntity::getCoef, draft.coef())
                .set(SettleCustomerLineEntity::getBonus, draft.bonus())
                .set(SettleCustomerLineEntity::getFinalAmount, draft.finalAmount())
                .set(SettleCustomerLineEntity::getRemark, draft.remark())
                .set(SettleCustomerLineEntity::getSortNo, draft.sortNo())
                .set(SettleCustomerLineEntity::getRuleVersion, OaMoneyUtils.RULE_VERSION)
                .set(SettleCustomerLineEntity::getCalcBasis, draft.calcBasis())
                .set(SettleCustomerLineEntity::getUpdatedAt, OaTime.now())
                .set(operator != null, SettleCustomerLineEntity::getUpdatedBy, operator));
    }

    private void insertLine(Long customerId, Draft draft) {
        SettleCustomerLineEntity line = factory.line(customerId, draft.row(), draft.ar(),
                draft.qty(), draft.amount(), draft.coef(), draft.bonus(), draft.finalAmount(),
                draft.remark(), draft.sortNo(), draft.calcBasis());
        DupKeyGuard.guard(() -> lineMapper.insert(line), SettleErrorCode.DUP_UKS);
    }

    private void removeLines(Long customerId, List<SettleCustomerLineEntity> oldLines,
            Set<Long> kept) {
        Set<Long> stale = new LinkedHashSet<>();
        for (SettleCustomerLineEntity line : oldLines) {
            if (line.getId() != null && !kept.contains(line.getId())) {
                stale.add(line.getId());
            }
        }
        if (stale.isEmpty()) {
            return;
        }
        lineMapper.delete(Wrappers.<SettleCustomerLineEntity>lambdaQuery()
                .eq(SettleCustomerLineEntity::getCustomerId, customerId)
                .in(SettleCustomerLineEntity::getId, stale));
    }

    // ---------------------------------------------------------------- 草行构建

    /**
     * 按提交顺序铺草行: 同一计价项可多条独立明细, 未提交项不生成零行.
     * 与供应商结算共用 OaMoneyUtils.settleLine 单次舍入: 未提前舍入 qty×ar × 系数% HALF_UP 取分 + 奖惩.
     */
    private static List<Draft> draftsOf(List<SettleCustomerValidator.LineSubmit> submits) {
        List<Draft> out = new ArrayList<>();
        int sortNo = 0;
        for (SettleCustomerValidator.LineSubmit submit : submits) {
            out.add(draftOf(submit, sortNo++));
        }
        return out;
    }

    private static Draft draftOf(SettleCustomerValidator.LineSubmit submit, int sortNo) {
        String pricingKey = submit.existing() == null ? submit.row().pricingKey()
                : existingPricingKey(submit.existing(), submit.row());
        return calcDraft(submit.id(), submit.row(), submit.ar(), submit.qty(), submit.coef(),
                submit.bonus(), submit.remark(), sortNo, pricingKey);
    }

    /** 原行快照键: 有 pricingKey 用原键 (不改写历史条件); 存量空键回填当前模板键 */
    private static String existingPricingKey(SettleCustomerLineEntity line,
            SettleCustomerTemplateQuery.Row row) {
        if (OaTexts.hasText(line.getPricingKey())) {
            return line.getPricingKey();
        }
        if (row != null) {
            return row.pricingKey();
        }
        return SettleCustomerMapping.pricingKeyOf(line);
    }

    private static Draft calcDraft(Long lineId, SettleCustomerTemplateQuery.Row row, BigDecimal ar,
            BigDecimal qty, Integer coef, BigDecimal bonus, String remark, int sortNo,
            String pricingKey) {
        OaMoneyUtils.LineCalc calc = OaMoneyUtils.settleLine(new OaMoneyUtils.LineInput(
                qty, ar, null, false, coef, bonus));
        return new Draft(lineId, row, ar, calc.qty(), calc.effective(), calc.coef(), calc.bonus(),
                calc.finalAmount(), remark, sortNo,
                OaJsonb.write(MoneyCalcBasisView.of(calc.basis())), pricingKey);
    }

    private static SettleCustomerPeriodDiffSupport.LineSnap snapOf(Draft draft) {
        return new SettleCustomerPeriodDiffSupport.LineSnap(draft.pricingKey(),
                OaMoneyUtils.decText(draft.qty()), draft.ar() == null ? "" : OaMoneyUtils.decText(draft.ar()),
                SettleCustomerMapping.effectiveAmountText(draft.amount()), draft.coef(),
                OaMoneyUtils.moneyText(draft.bonus()), OaMoneyUtils.moneyText(draft.finalAmount()),
                draft.remark() == null ? "" : draft.remark());
    }

    private static SettleCustomerPeriodDiffSupport.LineSnap snapOf(SettleCustomerLineEntity line) {
        return new SettleCustomerPeriodDiffSupport.LineSnap(
                SettleCustomerMapping.pricingKeyOf(line), OaMoneyUtils.decText(line.getQty()),
                line.getArPrice() == null ? "" : OaMoneyUtils.decText(line.getArPrice()),
                SettleCustomerMapping.effectiveAmountText(line.getAmount()),
                SettleCustomerMapping.coefOf(line.getCoef()),
                OaMoneyUtils.moneyText(SettleCustomerMapping.bonusOf(line.getBonus())),
                OaMoneyUtils.moneyText(SettleCustomerMapping.finalAmount(line)),
                OaTexts.text(line.getRemark()));
    }

    /** 快照草行 (lineId 非空 = 原位更新原行; row 非空 = 新建行/模板零行; pricingKey = 落库快照键) */
    public record Draft(Long lineId, SettleCustomerTemplateQuery.Row row, BigDecimal ar,
            BigDecimal qty, BigDecimal amount, Integer coef, BigDecimal bonus,
            BigDecimal finalAmount, String remark, int sortNo, String calcBasis,
            String pricingKey) {
    }
}
