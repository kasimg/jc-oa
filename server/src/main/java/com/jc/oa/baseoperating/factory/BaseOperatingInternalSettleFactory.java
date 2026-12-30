package com.jc.oa.baseoperating.factory;

import com.jc.oa.baseoperating.entity.BaseInternalSettlementLineEntity;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementLogEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingInternalSettleRefMapper.MountedDetailRow;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * 基地内部结算明细与留痕实体工厂（红线 E20: new + set 归口 factory/）。
 */
@Component
public class BaseOperatingInternalSettleFactory {

    public BaseInternalSettlementLineEntity newLine(
            long settlementId,
            MountedDetailRow detail,
            String attributionMonth,
            BigDecimal refDailyQty,
            OaMoneyUtils.LineCalc calc,
            String remark) {
        BaseInternalSettlementLineEntity line = new BaseInternalSettlementLineEntity();
        line.setSettlementId(settlementId);
        line.setProjectId(detail.projectId());
        line.setBaseId(detail.baseId());
        line.setAttributionMonth(attributionMonth);
        applyDetailSnapshot(line, detail);
        applyAmounts(line, refDailyQty, calc, remark);
        return line;
    }

    public void applyUpdate(
            BaseInternalSettlementLineEntity line,
            MountedDetailRow detail,
            BigDecimal refDailyQty,
            OaMoneyUtils.LineCalc calc,
            String remark) {
        if (detail != null) {
            applyDetailSnapshot(line, detail);
        }
        applyAmounts(line, refDailyQty, calc, remark);
    }

    public BaseInternalSettlementLogEntity log(
            long settlementId,
            Long lineId,
            String action,
            String reason,
            String beforeSnapshot,
            String afterSnapshot,
            BigDecimal totalBefore,
            BigDecimal totalAfter,
            Long operatorId,
            String operatorName) {
        BaseInternalSettlementLogEntity entity = new BaseInternalSettlementLogEntity();
        entity.setSettlementId(settlementId);
        entity.setLineId(lineId);
        entity.setAction(action);
        entity.setReason(OaTexts.text(reason));
        entity.setBeforeSnapshot(beforeSnapshot);
        entity.setAfterSnapshot(afterSnapshot);
        entity.setHeaderTotalBefore(OaMoneyUtils.cents(totalBefore));
        entity.setHeaderTotalAfter(OaMoneyUtils.cents(totalAfter));
        entity.setOperatorId(operatorId);
        entity.setOperatorName(OaTexts.text(operatorName));
        entity.stamp(OaTime.now());
        return entity;
    }

    private static void applyDetailSnapshot(BaseInternalSettlementLineEntity line, MountedDetailRow detail) {
        line.setPricingDetailId(detail.detailId());
        line.setStage(OaTexts.text(detail.stage()));
        line.setDataType(OaTexts.text(detail.dataType()));
        line.setUnit(OaTexts.text(detail.unit()));
        line.setQueue(OaTexts.text(detail.queue()));
    }

    private static void applyAmounts(
            BaseInternalSettlementLineEntity line,
            BigDecimal refDailyQty,
            OaMoneyUtils.LineCalc calc,
            String remark) {
        line.setRefDailyQty(OaTexts.nvl(refDailyQty));
        line.setApprovedQty(calc.qty());
        line.setUnitPrice(OaTexts.nvl(calc.price()));
        line.setCoef(calc.coef());
        line.setBonus(calc.bonus());
        line.setRawAmount(calc.rawProduct());
        line.setLineAmount(calc.finalAmount());
        line.setRuleVersion(OaMoneyUtils.RULE_VERSION);
        line.setCalcBasis(OaJsonb.write(calc.basis()));
        line.setRemark(OaTexts.text(OaTexts.trim(remark)));
    }
}
