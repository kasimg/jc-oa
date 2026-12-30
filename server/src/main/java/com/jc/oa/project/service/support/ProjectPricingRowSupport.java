package com.jc.oa.project.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.dto.ProjectPricingRowView;
import com.jc.oa.project.dto.ProjectPricingStageView;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.mapping.PricingConfigMapping;
import com.jc.oa.project.mapping.ProjectMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 平铺计价行读聚合 (V306): 同一客户环节块内 同一维度组 (data_type, unit 因子元组 + 队列 + 备注) 的各执行环节
 * 组合行合并为一条逻辑行, stages 按执行环节行序展开; 共用字段取首行组合行值
 * (ar/est/people/remark/queue 写侧已同值复制)。块序 = 一级明细 sort_no 序。
 */
public final class ProjectPricingRowSupport {

    private ProjectPricingRowSupport() {
    }

    private record RowKey(String customerStageId, String dimKey) {
    }

    private static final class RowBuilder {
        private final String customerStageId;
        private final String type;
        private final String unit;
        private final String queue;
        private final Object ar;
        private final Object est;
        private final int people;
        private final String remark;
        private final List<ProjectPricingStageView> stages = new ArrayList<>();

        private RowBuilder(String customerStageId, Map<String, String> vals, PrjPricingEntity combo) {
            this.customerStageId = customerStageId;
            this.type = OaTexts.firstNonBlank(vals.get(ProjectConstants.FACTOR_CODE_DATA_TYPE),
                    OaTexts.text(combo.getDataType()));
            this.unit = OaTexts.firstNonBlank(vals.get(ProjectConstants.FACTOR_CODE_UNIT),
                    OaTexts.text(combo.getUnit()));
            this.queue = OaTexts.blankToNull(combo.getQueue());
            this.ar = ProjectMapping.outPrice(combo.getArPrice());
            this.est = ProjectMapping.outNum(combo.getEstQty());
            this.people = combo.getSupplierHeadcount() == null ? 0 : combo.getSupplierHeadcount();
            this.remark = OaTexts.blankToNull(combo.getRemark());
        }

        private ProjectPricingRowView build() {
            return new ProjectPricingRowView(null, null, customerStageId, "", type, unit, queue, ar,
                    est, people, remark, stages, false, List.of(), false, List.of(), false, true);
        }
    }

    /** lineRows 已按 sort_no/id 排序; byLine = 一级明细 id → 二级组合行; stageCs = 执行环节 → 客户环节 id */
    public static List<ProjectPricingRowView> assemble(List<PrjPricingLineEntity> lineRows,
            Map<Long, List<PrjPricingEntity>> byLine, Map<String, String> stageCs) {
        Map<RowKey, RowBuilder> groups = new LinkedHashMap<>();
        for (PrjPricingLineEntity line : lineRows) {
            List<PrjPricingEntity> combos = byLine.get(line.getId());
            if (combos == null) {
                continue;
            }
            String stage = OaTexts.text(line.getStage());
            String csId = stageCs.getOrDefault(stage, OaConstants.EMPTY);
            for (PrjPricingEntity combo : combos) {
                Map<String, String> vals = valsOf(combo);
                RowKey key = new RowKey(csId,
                        PricingComboSupport.itemKey(vals, combo.getQueue(), combo.getRemark()));
                RowBuilder builder = groups.computeIfAbsent(key,
                        k -> new RowBuilder(csId, vals, combo));
                builder.stages.add(stageView(combo, stage));
            }
        }
        List<ProjectPricingRowView> out = new ArrayList<>();
        for (RowBuilder builder : groups.values()) {
            out.add(builder.build());
        }
        return out;
    }

    private static Map<String, String> valsOf(PrjPricingEntity combo) {
        Map<String, String> parsed = PricingConfigMapping.parseVals(combo.getFactorVals());
        if (!parsed.isEmpty()) {
            return parsed;
        }
        Map<String, String> legacy = new LinkedHashMap<>();
        legacy.put(ProjectConstants.FACTOR_CODE_DATA_TYPE, OaTexts.text(combo.getDataType()));
        legacy.put(ProjectConstants.FACTOR_CODE_UNIT, OaTexts.text(combo.getUnit()));
        return legacy;
    }

    private static ProjectPricingStageView stageView(PrjPricingEntity combo, String stage) {
        return new ProjectPricingStageView(OaTexts.text(stage), String.valueOf(combo.getId()),
                ProjectMapping.outPrice(combo.getApPrice()),
                ProjectMapping.outNum(combo.getBaseDone()),
                ProjectMapping.outNum(combo.getDoneManual()),
                ProjectMapping.outNum(ProjectMapping.comboDone(combo.getBaseDone(),
                        combo.getDoneManual())),
                java.util.List.of());
    }
}
