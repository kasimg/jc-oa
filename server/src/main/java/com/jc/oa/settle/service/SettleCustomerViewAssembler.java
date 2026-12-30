package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.dto.MoneyCalcBasisView;
import com.jc.oa.settle.dto.SettleCustomerCycleView;
import com.jc.oa.settle.dto.SettleCustomerDetailView;
import com.jc.oa.settle.dto.SettleCustomerLineView;
import com.jc.oa.settle.dto.SettleCustomerPeriodView;
import com.jc.oa.settle.dto.SettleCustomerSupplierLineView;
import com.jc.oa.settle.dto.SettleCustomerView;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 客户对账视图装配 (V346): 客户计价行主行 + 下挂关联执行计价明细 + 各供应商结算侧;
 * 客户金额每行只计一次; 已保存快照优先, 未保存用当前客户计价行铺模板。
 */
@Component
@RequiredArgsConstructor
public class SettleCustomerViewAssembler {

    public SettleCustomerView build(SettleProjectRefMapper.CustomerProjRef project, String month,
            List<SettleCustomerTemplateQuery.Row> templates,
            List<SettleCustomerTemplateQuery.Row> allRows,
            List<SettleCustomerLineEntity> storedRows, boolean exists, BigDecimal headerTotal,
            SettleCustomerSupplierQuery.Loaded loaded, List<SettleProjectRefMapper.ExecDetailRef> execDetails,
            Map<String, String> stageToCs, com.jc.oa.settle.dto.SettleCustomerApplyView apply,
            SettleCustomerCycleView cycle, List<SettleCustomerPeriodView> periods, boolean needsVerify) {
        List<SettleCustomerSeedSupport.Seed> seeds =
                SettleCustomerSeedSupport.seeds(templates, storedRows, exists);
        for (SettleCustomerSupplierLineView line : loaded.settledLines()) {
            SettleCustomerSeedSupport.Seed hit = SettleCustomerSeedSupport.seedOf(seeds, line);
            if (hit != null) {
                hit.settled.add(line);
            }
        }
        List<SettleCustomerLineView> lines = new ArrayList<>();
        for (SettleCustomerSeedSupport.Seed seed : seeds) {
            lines.add(lineView(seed, exists, execDetails));
        }
        BigDecimal total = exists ? OaTexts.nvl(headerTotal) : BigDecimal.ZERO;
        return new SettleCustomerView(project.pcode(), OaTexts.text(project.pname()), month, exists,
                exists, SettleMapping.moneyOut(total), lines, apply,
                SettleMapping.moneyOut(loaded.settledTotal()), loaded.settledLines(),
                SettleMapping.moneyOut(loaded.pendingTotal()), cycle, periods, needsVerify,
                SettleCustomerTemplateQuery.options(allRows));
    }

    // ---------------------------------------------------------------- 主行视图 + 关联明细
    private SettleCustomerLineView lineView(SettleCustomerSeedSupport.Seed seed, boolean exists,
            List<SettleProjectRefMapper.ExecDetailRef> execDetails) {
        List<ProjectDetail> linked = linkedDetails(seed, execDetails);
        List<SettleCustomerDetailView> details = detailsOf(seed, linked);
        BigDecimal supplierTotal = BigDecimal.ZERO;
        for (SettleCustomerSupplierLineView line : seed.settled) {
            BigDecimal amount = OaTexts.num(line.amount());
            supplierTotal = supplierTotal.add(amount == null ? BigDecimal.ZERO : amount);
        }
        Object diff = exists ? SettleMapping.moneyOut(
                SettleCustomerMapping.diff(seed.finalAmount, supplierTotal)) : null;
        Object ar = seed.ar == null ? "" : SettleMapping.decOut(seed.ar);
        return new SettleCustomerLineView(seed.id, seed.customerPricingId, seed.pricingKey,
                seed.customerStageId, seed.customerStageName, seed.stage, seed.type, seed.unit,
                seed.queue, seed.pricingRemark, ar, SettleMapping.decOut(seed.qty),
                SettleCustomerMapping.effectiveAmountText(seed.amount), seed.coef,
                SettleMapping.moneyOut(seed.bonus),
                SettleMapping.moneyOut(seed.finalAmount), seed.remark,
                SettleMapping.moneyOut(supplierTotal), diff, details, calcOf(seed, exists));
    }

    /** 关联执行计价明细: 优先项目当前明细表; 存量/历史行按供应商行补齐 */
    private List<SettleCustomerDetailView> detailsOf(SettleCustomerSeedSupport.Seed seed,
            List<ProjectDetail> linked) {
        Map<String, SettleCustomerDetailView> out = new LinkedHashMap<>();
        for (ProjectDetail detail : linked) {
            List<SettleCustomerSupplierLineView> lines = supplierLinesFor(seed, detail.id());
            out.put(detail.id(), detailView(detail.id(), detail.id(), seed.customerPricingId,
                    detail.stage(), detail.type(), detail.unit(), detail.queue(), detail.remark(), lines));
        }
        for (SettleCustomerSupplierLineView line : seed.settled) {
            String detailId = OaTexts.blankToNull(line.detailId());
            String key = detailId == null ? syntheticKey(line) : detailId;
            SettleCustomerDetailView existing = out.get(key);
            if (existing != null) {
                continue;
            }
            List<SettleCustomerSupplierLineView> lines = supplierLinesFor(seed, key);
            out.put(key, detailView(detailId == null ? "" : detailId, line.detailId(), seed.customerPricingId,
                    line.stage(), line.type(), line.unit(), line.queue(), line.pricingRemark(), lines));
        }
        return new ArrayList<>(out.values());
    }

    private static String syntheticKey(SettleCustomerSupplierLineView line) {
        return String.join("|", line.stage(), line.type(), line.unit(), line.queue(), line.pricingRemark());
    }

    private List<SettleCustomerSupplierLineView> supplierLinesFor(SettleCustomerSeedSupport.Seed seed, String detailId) {
        List<SettleCustomerSupplierLineView> out = new ArrayList<>();
        for (SettleCustomerSupplierLineView line : seed.settled) {
            String lineDetail = OaTexts.blankToNull(line.detailId());
            String key = lineDetail == null ? syntheticKey(line) : lineDetail;
            if (key.equals(detailId)) {
                out.add(line);
            }
        }
        return out;
    }

    private static SettleCustomerDetailView detailView(String detailId, String comboId,
            String customerPricingId, String stage, String type, String unit, String queue,
            String pricingRemark, List<SettleCustomerSupplierLineView> lines) {
        BigDecimal total = BigDecimal.ZERO;
        for (SettleCustomerSupplierLineView line : lines) {
            BigDecimal n = OaTexts.num(line.amount());
            total = total.add(n == null ? BigDecimal.ZERO : n);
        }
        return new SettleCustomerDetailView(detailId, comboId, customerPricingId,
                OaTexts.text(stage), OaTexts.text(type), OaTexts.text(unit), OaTexts.text(queue),
                OaTexts.text(pricingRemark), SettleMapping.moneyOut(total), lines);
    }

    /** 客户结算行计算依据: 已存 JSONB 原样返回; 历史行按已确认金额合成; 未录入模板无依据 */
    private static MoneyCalcBasisView calcOf(SettleCustomerSeedSupport.Seed seed, boolean exists) {
        if (OaTexts.hasText(seed.storedCalcBasis)) {
            return OaJsonb.read(seed.storedCalcBasis, MoneyCalcBasisView.class);
        }
        if (!exists) {
            return null;
        }
        String ruleVersion = OaTexts.hasText(seed.storedRuleVersion) ? seed.storedRuleVersion : "LEGACY";
        String amount = SettleMapping.decOut(seed.amount);
        String rawProduct = seed.ar == null ? "0" : amount;
        BigDecimal scaledRaw = seed.mixedCoef || seed.multiRow ? seed.scaledSum
                : OaMoneyUtils.scaledPreRound(seed.amount, seed.coef);
        BigDecimal scaledRounded = OaMoneyUtils.cents(scaledRaw);
        String finalMoney = OaMoneyUtils.moneyText(seed.finalAmount);
        return new MoneyCalcBasisView(ruleVersion, SettleMapping.decOut(seed.qty),
                seed.ar == null ? "" : SettleMapping.decOut(seed.ar), null, seed.coef, rawProduct,
                OaMoneyUtils.exactText(scaledRaw), OaMoneyUtils.moneyText(scaledRounded), false,
                OaMoneyUtils.moneyText(seed.bonus), finalMoney);
    }

    private List<ProjectDetail> linkedDetails(SettleCustomerSeedSupport.Seed seed,
            List<SettleProjectRefMapper.ExecDetailRef> execDetails) {
        List<ProjectDetail> out = new ArrayList<>();
        if (OaTexts.hasText(seed.customerPricingId)) {
            Long cpId = OaTexts.longOr(seed.customerPricingId, null);
            for (SettleProjectRefMapper.ExecDetailRef d : execDetails) {
                if (cpId != null && cpId.equals(d.customerPricingId())) {
                    out.add(new ProjectDetail(String.valueOf(d.cid()), d.stage(), d.dataType(),
                            d.unit(), d.queue(), d.remark()));
                }
            }
        }
        return out;
    }

    private record ProjectDetail(String id, String stage, String type, String unit, String queue,
            String remark) {
    }
}
