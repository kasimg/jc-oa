package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.project.entity.PrjPricingBaseEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.enums.ProjectLogActionEnum;
import com.jc.oa.project.mapper.PrjBaseRefMapper;
import com.jc.oa.project.mapper.PrjPricingBaseMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjSupplierRefMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.support.ProjectPricingLockSupport;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 平铺改单位时已挂载供应商与基地行同步及历史台账留痕 (变更前快照须在明细落新单位前采集). */
@Component
@Transactional
@RequiredArgsConstructor
public class ProjectFlatPricingMountWriter {

    private static final String SEP = " · ";

    private final PrjPricingMapper pricingMapper;
    private final PrjPricingBaseMapper pricingBaseMapper;
    private final PrjSupplierRefMapper supplierRefMapper;
    private final PrjBaseRefMapper baseRefMapper;
    private final ProjectLogWriter logs;
    private final ProjectPricingHistoryHook pricingHistoryHook;

    record BeforeLine(Long supplierId, List<PricingHistoryInput.SupplierLine> lines) {
    }

    record Capture(List<PrjPricingEntity> mounts, List<BeforeLine> before,
            List<PrjPricingBaseEntity> baseMounts, List<PricingHistoryInput.BaseLine> beforeBases) {
    }

    /** 明细更新前调用: 查供应商与基地挂载行并在单位变更时记录变更前快照 */
    public Capture capture(PrjPricingEntity detail, boolean unitChanged) {
        List<PrjPricingEntity> mounts = pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, detail.getProjectId())
                .eq(PrjPricingEntity::getCombinationRowId, detail.getId())
                .isNotNull(PrjPricingEntity::getSupplierId).orderByAsc(PrjPricingEntity::getId));
        Map<Long, List<PricingHistoryInput.SupplierLine>> before = new LinkedHashMap<>();
        if (unitChanged) {
            for (PrjPricingEntity m : mounts) {
                before.computeIfAbsent(m.getSupplierId(),
                        sup -> pricingHistoryHook.captureSupplier(detail.getProjectId(), sup));
            }
        }
        List<BeforeLine> lines = before.entrySet().stream()
                .map(e -> new BeforeLine(e.getKey(), e.getValue())).toList();
        List<PrjPricingBaseEntity> baseMounts = unitChanged
                ? pricingBaseMapper.selectList(Wrappers.<PrjPricingBaseEntity>lambdaQuery()
                        .eq(PrjPricingBaseEntity::getProjectId, detail.getProjectId())
                        .eq(PrjPricingBaseEntity::getExecutionDetailId, detail.getId())
                        .orderByAsc(PrjPricingBaseEntity::getSortNo)
                        .orderByAsc(PrjPricingBaseEntity::getId))
                : List.of();
        List<PricingHistoryInput.BaseLine> beforeBases = unitChanged && !baseMounts.isEmpty()
                ? pricingHistoryHook.captureBaseDetail(detail.getProjectId(), detail.getId())
                : List.of();
        return new Capture(mounts, lines, baseMounts, beforeBases);
    }

    /** 明细落库后调用: 同步供应商单位并在单位变更时清空供应商与基地参考价及留痕 */
    public void apply(PrjPricingEntity detail, String stage, String oldType, String oldUnit,
            String newType, String newUnit, boolean unitChanged, Capture capture) {
        if (!capture.mounts().isEmpty()) {
            updateMounts(capture.mounts(), newType, newUnit, unitChanged);
            recordResets(detail, stage, oldType, oldUnit, newUnit, capture.before());
        }
        if (unitChanged && !capture.baseMounts().isEmpty()) {
            clearBasePrices(capture.baseMounts());
            recordBaseResets(detail, stage, oldType, oldUnit, newUnit, capture.beforeBases());
        }
    }

    private void clearBasePrices(List<PrjPricingBaseEntity> baseMounts) {
        for (PrjPricingBaseEntity baseMount : baseMounts) {
            if (baseMount.getApPrice() != null) {
                pricingBaseMapper.update(null, Wrappers.<PrjPricingBaseEntity>lambdaUpdate()
                        .eq(PrjPricingBaseEntity::getId, baseMount.getId())
                        .set(PrjPricingBaseEntity::getApPrice, null));
            }
        }
    }

    private void recordBaseResets(PrjPricingEntity detail, String stage, String oldType, String oldUnit,
            String newUnit, List<PricingHistoryInput.BaseLine> beforeBases) {
        String desc = "执行计价明细「" + OaTexts.text(stage) + SEP + oldType + SEP + oldUnit
                + "」计价单位改为「" + newUnit + "」，已清空已挂载基地的执行参考价";
        for (PricingHistoryInput.BaseLine b : beforeBases) {
            String baseName = OaTexts.firstNonBlank(b.baseName(), baseRefMapper.baseNameOf(b.baseId()));
            logs.change(detail.getProjectId(), ProjectLogActionEnum.PRICING_MAINTAIN, baseName,
                    oldUnit, newUnit, desc);
        }
        pricingHistoryHook.recordBaseChanges(detail.getProjectId(), beforeBases,
                pricingHistoryHook.captureBaseDetail(detail.getProjectId(), detail.getId()),
                PricingHistoryConstants.REASON_EXEC_BASE_UNIT_RESET, null, "exec_unit_reset");
    }

    private void updateMounts(List<PrjPricingEntity> mounts, String newType, String newUnit,
            boolean unitChanged) {
        String factorVals = ProjectFlatPricingStageWriter.valsJson(newType, newUnit);
        for (PrjPricingEntity m : mounts) {
            LambdaUpdateWrapper<PrjPricingEntity> uw = Wrappers.<PrjPricingEntity>lambdaUpdate()
                    .eq(PrjPricingEntity::getId, m.getId()).set(PrjPricingEntity::getDataType, newType)
                    .set(PrjPricingEntity::getUnit, newUnit).set(PrjPricingEntity::getFactorVals, factorVals);
            if (unitChanged && ProjectPricingLockSupport.hasPriceConfig(m)) {
                uw.set(PrjPricingEntity::getApPrice, null)
                        .set(PrjPricingEntity::getRanges, ProjectMapping.toJson(List.of()));
            }
            pricingMapper.update(null, uw);
        }
    }

    private void recordResets(PrjPricingEntity detail, String stage, String oldType, String oldUnit,
            String newUnit, List<BeforeLine> before) {
        String desc = "执行计价明细「" + OaTexts.text(stage) + SEP + oldType + SEP + oldUnit
                + "」计价单位改为「" + newUnit + "」，已同步挂载供应商计价单位并清空已配置的执行参考价与价格区间";
        for (BeforeLine e : before) {
            String supName = ProjectPricingSupport.supName(supplierRefMapper, e.supplierId());
            logs.change(detail.getProjectId(), ProjectLogActionEnum.PRICING_MAINTAIN, supName,
                    oldUnit, newUnit, desc);
            pricingHistoryHook.recordSupplierChanges(detail.getProjectId(), e.supplierId(), e.lines(),
                    pricingHistoryHook.captureSupplier(detail.getProjectId(), e.supplierId()),
                    PricingHistoryConstants.REASON_EXEC_UNIT_RESET, null, "exec_unit_reset");
        }
    }
}
