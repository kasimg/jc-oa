package com.jc.oa.settle.service;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.dto.MoneyCalcBasisView;
import com.jc.oa.settle.dto.SettleCustomerPeriodLineView;
import com.jc.oa.settle.dto.SettleCustomerPeriodView;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleCustomerHistoryRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerHistoryMapping;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 客户结算期视图装配 (ticket 03): 单期头 + 明细快照 + 业务发生时归属快照 + 待核实标注。
 */
@Component
@RequiredArgsConstructor
public class SettleCustomerPeriodAssembler {

    /** 逐笔结算期视图 (head 已加载, lines 按 sort_no/id 排好; history = 该记录留痕行) */
    public SettleCustomerPeriodView view(SettleCustomerEntity head,
            List<SettleCustomerLineEntity> lines,
            List<SettleCustomerHistoryRefMapper.TrailRow> history) {
        List<SettleCustomerPeriodLineView> lineViews = new ArrayList<>();
        for (SettleCustomerLineEntity line : lines) {
            lineViews.add(lineView(line));
        }
        List<String> pending = SettleCustomerPeriodMapping.pendingVerify(head);
        int version = head.getVersion() == null ? 1 : head.getVersion();
        return new SettleCustomerPeriodView(String.valueOf(head.getId()),
                OaTexts.text(head.getPeriod()), SettleMapping.date(head.getStartOn()),
                SettleMapping.date(head.getEndOn()),
                SettleCustomerPeriodMapping.modeOf(head.getSettlementMode()),
                SettleMapping.moneyOut(head.getAmountTotal()),
                lineViews.size(), SettleCustomerPeriodMapping.legacy(head), !pending.isEmpty(),
                pending, SettleCustomerPeriodMapping.snapshot(head), lineViews, version,
                SettleMapping.minute(head.getCreatedAt()), SettleMapping.minute(head.getUpdatedAt()),
                OaTexts.text(head.getRemark()), OaTexts.text(head.getCreatedByName()),
                SettleCustomerHistoryMapping.views(history));
    }

    /** 单期明细行视图 (沿用客户计价行快照与 V348 计算依据; 历史行按已确认金额合成) */
    public SettleCustomerPeriodLineView lineView(SettleCustomerLineEntity line) {
        String key = OaTexts.hasText(line.getPricingKey()) ? line.getPricingKey()
                : SettleCustomerMapping.pricingKey(line.getCustomerStageId(), line.getDataType(),
                        line.getUnit(), line.getQueue(), line.getPricingRemark());
        String cpId = line.getCustomerPricingId() == null ? ""
                : String.valueOf(line.getCustomerPricingId());
        Object ar = line.getArPrice() == null ? "" : SettleMapping.decOut(line.getArPrice());
        int coef = SettleCustomerMapping.coefOf(line.getCoef());
        java.math.BigDecimal bonus = SettleCustomerMapping.bonusOf(line.getBonus());
        java.math.BigDecimal finalAmount = SettleCustomerMapping.finalAmount(line);
        String lineId = line.getId() == null ? "" : String.valueOf(line.getId());
        return new SettleCustomerPeriodLineView(lineId, cpId, key,
                OaTexts.text(line.getCustomerStageId()), OaTexts.text(line.getCustomerStageName()),
                OaTexts.text(line.getStage()), OaTexts.text(line.getDataType()),
                OaTexts.text(line.getUnit()), OaTexts.text(line.getQueue()),
                OaTexts.text(line.getPricingRemark()), ar, SettleMapping.decOut(line.getQty()),
                SettleCustomerMapping.effectiveAmountText(line.getAmount()), coef,
                SettleMapping.moneyOut(bonus),
                SettleMapping.moneyOut(finalAmount), OaTexts.text(line.getRemark()), calcOf(line));
    }

    /** 计算依据: 已存 JSONB 原样返回; 历史行按已确认金额合成 LEGACY 依据 */
    private static MoneyCalcBasisView calcOf(SettleCustomerLineEntity line) {
        if (OaTexts.hasText(line.getCalcBasis())) {
            return OaJsonb.read(line.getCalcBasis(), MoneyCalcBasisView.class);
        }
        String rule = OaTexts.hasText(line.getRuleVersion()) ? line.getRuleVersion() : "LEGACY";
        String qty = SettleMapping.decOut(line.getQty());
        String price = line.getArPrice() == null ? "" : SettleMapping.decOut(line.getArPrice());
        String raw = line.getArPrice() == null ? "0"
                : com.jc.oa.common.base.OaMoneyUtils.exactText(
                        com.jc.oa.common.base.OaMoneyUtils.mul(line.getQty(), line.getArPrice()));
        int coef = SettleCustomerMapping.coefOf(line.getCoef());
        java.math.BigDecimal scaledRaw = com.jc.oa.common.base.OaMoneyUtils.scaledPreRound(
                line.getAmount(), coef);
        java.math.BigDecimal scaledRounded = com.jc.oa.common.base.OaMoneyUtils.cents(scaledRaw);
        String finalMoney = SettleMapping.moneyOut(SettleCustomerMapping.finalAmount(line));
        return new MoneyCalcBasisView(rule, qty, price, null, coef, raw,
                com.jc.oa.common.base.OaMoneyUtils.exactText(scaledRaw),
                com.jc.oa.common.base.OaMoneyUtils.moneyText(scaledRounded), false,
                SettleMapping.moneyOut(SettleCustomerMapping.bonusOf(line.getBonus())), finalMoney);
    }
}
