package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.service.ProjectNoQuery;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleCustomerSupplierLineView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.mapper.SettleApplyLineMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户对账执行侧装载 (V346 统一口径): 已结算申请 → 供应商应付明细; 审批中 (待商务/供应商/总经办/财务)
 * → 待结算明细; 草稿/已回退不计。行归属优先取单据快照, 存量回退执行明细归属或 5 元组兼容匹配。
 */
@Component
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class SettleCustomerSupplierQuery {

    private final SettleApplyLineMapper lineMapper;
    private final SettleViewAssembler viewAssembler;
    private final SettleLookupService lookup;
    private final ProjectNoQuery projectNoQuery;

    /** 装载结果 */
    public record Loaded(BigDecimal settledTotal, BigDecimal pendingTotal,
            List<SettleCustomerSupplierLineView> settledLines,
            List<SettleCustomerSupplierLineView> pendingLines) {
    }

    public Loaded load(SettleProjectRefMapper.CustomerProjRef project, String month,
            List<SettleApplyEntity> applies, List<SettleCustomerTemplateQuery.Row> templates,
            List<SettleProjectRefMapper.ExecDetailRef> details, Map<String, String> stageToCs) {
        Map<Long, SettleProjectRefMapper.ExecDetailRef> detailById = new LinkedHashMap<>();
        for (SettleProjectRefMapper.ExecDetailRef d : details) {
            detailById.put(d.cid(), d);
        }
        Map<String, SettleCustomerTemplateQuery.Row> byKey = new LinkedHashMap<>();
        Map<String, SettleCustomerTemplateQuery.Row> byId = new LinkedHashMap<>();
        for (SettleCustomerTemplateQuery.Row row : templates) {
            byKey.put(row.pricingKey(), row);
            if (row.customerPricingId() != null) {
                byId.put(String.valueOf(row.customerPricingId()), row);
            }
        }
        List<SettleApplyEntity> relevant = applies.stream()
                .filter(a -> isRelevant(a.getStatus()))
                .sorted(Comparator.comparing(SettleApplyEntity::getId)).toList();
        if (relevant.isEmpty()) {
            return new Loaded(BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of());
        }
        List<Long> ids = relevant.stream().map(SettleApplyEntity::getId).toList();
        Map<Long, List<SettleApplyLineEntity>> byApply = new LinkedHashMap<>();
        for (SettleApplyLineEntity l : lineMapper.selectList(Wrappers.<SettleApplyLineEntity>lambdaQuery()
                .in(SettleApplyLineEntity::getApplyId, ids).orderByAsc(SettleApplyLineEntity::getId))) {
            byApply.computeIfAbsent(l.getApplyId(), k -> new ArrayList<>()).add(l);
        }
        Map<Long, String> stages = viewAssembler.loadStages();
        Map<Long, String> supNames = lookup.supplierNames();
        Accumulator acc = new Accumulator();
        for (SettleApplyEntity apply : relevant) {
            List<SettleApplyLineEntity> lines = byApply.getOrDefault(apply.getId(), List.of());
            if (lines.isEmpty()) {
                acc.addLineLess(apply);
            }
            for (SettleApplyLineEntity line : lines) {
                acc.add(apply, line, stages, supNames, detailById, byKey, byId, stageToCs);
            }
        }
        return acc.build();
    }

    /** 计入统计的状态: 已结算 + 四类审批中 (1..5); 草稿/已回退不计 */
    private static boolean isRelevant(Integer status) {
        return status != null && status >= SettleConstants.APPLY_STATUS_BIZ
                && status <= SettleConstants.APPLY_STATUS_SETTLED;
    }

    /** 累加器: 按状态分 settled/pending 两组 */
    private final class Accumulator {
        private BigDecimal settledTotal = BigDecimal.ZERO;
        private BigDecimal pendingTotal = BigDecimal.ZERO;
        private final List<SettleCustomerSupplierLineView> settled = new ArrayList<>();
        private final List<SettleCustomerSupplierLineView> pending = new ArrayList<>();

        void addLineLess(SettleApplyEntity apply) {
            BigDecimal amount = SettlePayableSupport.applyTotal(apply, List.of());
            if (SettlePayableSupport.settledApply(apply)) {
                settledTotal = settledTotal.add(amount);
            } else {
                pendingTotal = pendingTotal.add(amount);
            }
        }

        void add(SettleApplyEntity apply, SettleApplyLineEntity line, Map<Long, String> stages,
                Map<Long, String> supNames,
                Map<Long, SettleProjectRefMapper.ExecDetailRef> detailById,
                Map<String, SettleCustomerTemplateQuery.Row> byKey,
                Map<String, SettleCustomerTemplateQuery.Row> byId,
                Map<String, String> stageToCs) {
            BigDecimal amount = effective(line);
            String stage = stages.getOrDefault(line.getId(), EMPTY);
            Route route = route(line, stage, detailById, byKey, byId, stageToCs);
            String pricingKey = route.template() != null ? route.template().pricingKey()
                    : SettleCustomerMapping.pricingKey(route.csId(), line.getDataType(), line.getUnit(),
                            line.getQueue(), line.getPricingRemark());
            Object price = line.getPrice() == null ? EMPTY : SettleMapping.decOut(line.getPrice());
            SettleCustomerSupplierLineView view = new SettleCustomerSupplierLineView(pricingKey,
                    route.csId(), stage, projectNoQuery.supNo(apply.getSupplierId()),
                    supNames.getOrDefault(apply.getSupplierId(), EMPTY), OaTexts.text(apply.getCode()),
                    OaTexts.text(line.getDataType()), OaTexts.text(line.getUnit()),
                    OaTexts.text(line.getQueue()), OaTexts.text(line.getPricingRemark()),
                    SettleMapping.decOut(line.getQty()), price,
                    line.getCoef() == null ? 100 : line.getCoef(),
                    SettleMapping.moneyOut(OaTexts.nvl(line.getBonus())), SettleMapping.moneyOut(amount),
                    route.customerPricingId(), route.detailId());
            if (SettlePayableSupport.settledApply(apply)) {
                settledTotal = settledTotal.add(amount);
                settled.add(view);
            } else {
                pendingTotal = pendingTotal.add(amount);
                pending.add(view);
            }
        }

        private static BigDecimal effective(SettleApplyLineEntity line) {
            return SettleLineStore.finalOf(line);
        }

        private static Route route(SettleApplyLineEntity line, String stage,
                Map<Long, SettleProjectRefMapper.ExecDetailRef> detailById,
                Map<String, SettleCustomerTemplateQuery.Row> byKey,
                Map<String, SettleCustomerTemplateQuery.Row> byId,
                Map<String, String> stageToCs) {
            SettleProjectRefMapper.ExecDetailRef detail = line.getCombinationRowId() == null ? null
                    : detailById.get(line.getCombinationRowId());
            Long cpId = line.getCustomerPricingId() != null ? line.getCustomerPricingId()
                    : (detail == null ? null : detail.customerPricingId());
            SettleCustomerTemplateQuery.Row tpl = resolveTemplate(line, stage, cpId, byKey, byId, stageToCs);
            String csId = resolveCs(tpl, stage, stageToCs);
            String cpStr = tpl != null && tpl.customerPricingId() != null
                    ? String.valueOf(tpl.customerPricingId())
                    : (cpId == null ? EMPTY : String.valueOf(cpId));
            String detailId = line.getCombinationRowId() == null ? EMPTY
                    : String.valueOf(line.getCombinationRowId());
            return new Route(tpl, csId, cpStr, detailId);
        }

        private static SettleCustomerTemplateQuery.Row resolveTemplate(SettleApplyLineEntity line,
                String stage, Long cpId, Map<String, SettleCustomerTemplateQuery.Row> byKey,
                Map<String, SettleCustomerTemplateQuery.Row> byId, Map<String, String> stageToCs) {
            SettleCustomerTemplateQuery.Row tpl = cpId == null ? null : byId.get(String.valueOf(cpId));
            if (tpl != null || cpId != null) {
                return tpl;
            }
            String csId = stageToCs.getOrDefault(stage, EMPTY);
            return byKey.get(SettleCustomerMapping.pricingKey(csId, line.getDataType(),
                    line.getUnit(), line.getQueue(), line.getPricingRemark()));
        }

        private static String resolveCs(SettleCustomerTemplateQuery.Row tpl, String stage,
                Map<String, String> stageToCs) {
            if (tpl == null) {
                return stageToCs.getOrDefault(stage, EMPTY);
            }
            return tpl.customerStageId() == null ? EMPTY : String.valueOf(tpl.customerStageId());
        }

        Loaded build() {
            return new Loaded(settledTotal, pendingTotal, settled, pending);
        }
    }

    private record Route(SettleCustomerTemplateQuery.Row template, String csId,
            String customerPricingId, String detailId) {
    }
}
