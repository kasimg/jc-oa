package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.service.PricingHistoryWriter;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleApplyLineMapper;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算域历史计价台账钩子 (ticket 06): 客户结算保存/更正与供应商结算申请提交/审批/结算后
 * 自动把当时快照沉淀到历史计价台账 (原单与行 id 保留可追溯, 不增加经办人手工步骤).
 */
@Component
@RequiredArgsConstructor
public class SettlePricingHistoryHook {

    private final PricingHistoryWriter historyWriter;
    private final SettleApplyLineMapper applyLineMapper;

    public void recordCustomerSaved(SettleCustomerEntity saved, List<SettleCustomerLineEntity> lines,
            boolean correction, String reason) {
        String mode = SettleCustomerPeriodMapping.modeOf(saved.getSettlementMode());
        List<PricingHistoryInput.CustomerSettlementLine> lineInputs = new ArrayList<>();
        for (SettleCustomerLineEntity line : lines == null ? List.<SettleCustomerLineEntity>of() : lines) {
            lineInputs.add(customerLine(line));
        }
        historyWriter.recordCustomerSettlement(new PricingHistoryInput.CustomerSettlement(
                saved.getId(), saved.getVersion(), saved.getProjectId(), saved.getSnapshotProjectCode(),
                saved.getSnapshotProjectName(), saved.getPeriod(), saved.getStartOn(), saved.getEndOn(),
                mode, saved.getAmountTotal(), saved.getSnapshotCustomerId(), saved.getSnapshotCustomerName(),
                saved.getSnapshotIndustry(), saved.getSnapshotOwner(), saved.getSnapshotPm(), lineInputs,
                correction, OaTexts.text(reason)));
    }

    public void recordApplyStatus(SettleApplyEntity apply, int status, String event, String reason) {
        recordApplyStatus(apply, status, event, reason, apply.getVersion());
    }

    public void recordApplyStatus(SettleApplyEntity apply, int status, String event, String reason,
            Integer version) {
        List<SettleApplyLineEntity> lines = applyLineMapper.selectList(
                Wrappers.<SettleApplyLineEntity>lambdaQuery()
                        .eq(SettleApplyLineEntity::getApplyId, apply.getId())
                        .orderByAsc(SettleApplyLineEntity::getId));
        List<PricingHistoryInput.ExecutionSettlementLine> lineInputs = new ArrayList<>();
        for (SettleApplyLineEntity line : lines) {
            lineInputs.add(executionLine(line));
        }
        historyWriter.recordExecutionSettlement(new PricingHistoryInput.ExecutionSettlement(
                apply.getId(), apply.getCode(), apply.getProjectId(), apply.getProjectName(),
                apply.getSupplierId(), apply.getSupplierName(), apply.getPeriod(), apply.getPayMonth(),
                status, event, version,
                apply.getSettledAt() == null ? null : apply.getSettledAt().toLocalDate(),
                OaTexts.text(reason), lineInputs));
    }

    private static PricingHistoryInput.CustomerSettlementLine customerLine(
            SettleCustomerLineEntity line) {
        return new PricingHistoryInput.CustomerSettlementLine(line.getId(), line.getCustomerPricingId(),
                line.getPricingKey(), line.getCustomerStageId(), line.getCustomerStageName(), line.getStage(),
                line.getDataType(), line.getUnit(), line.getQueue(), line.getPricingRemark(),
                line.getArPrice(), line.getQty(), line.getAmount(),
                com.jc.oa.settle.mapping.SettleCustomerMapping.coefOf(line.getCoef()),
                com.jc.oa.settle.mapping.SettleCustomerMapping.bonusOf(line.getBonus()),
                com.jc.oa.settle.mapping.SettleCustomerMapping.finalAmount(line),
                line.getRemark(), line.getCalcBasis());
    }

    private static PricingHistoryInput.ExecutionSettlementLine executionLine(
            SettleApplyLineEntity line) {
        return new PricingHistoryInput.ExecutionSettlementLine(line.getId(), line.getCombinationRowId(),
                line.getCustomerPricingId(), line.getDataType(), line.getUnit(), line.getQueue(),
                line.getPricingRemark(), line.getRemark(), line.getQty(), line.getPrice(), line.getAmount(),
                line.getBonus(), line.getCoef(), line.getListPrice(), line.getPriceEdited(),
                line.getAmountEdited(), line.getFinalAmount(), line.getCalcBasis());
    }
}
