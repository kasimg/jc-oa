package com.jc.oa.project.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.mapper.PrjDictRefMapper;
import com.jc.oa.project.service.ProjectFlatPricingValidator.DetailPlan;
import com.jc.oa.project.service.ProjectFlatPricingValidator.RowPlan;
import com.jc.oa.project.service.ProjectFlatPricingValidator.StagePlan;
import com.jc.oa.project.service.support.PricingConfigSupport;
import com.jc.oa.project.service.support.ProjectPricingLineSupport;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 平铺客户计价行/执行环节/执行明细的归一与校验 (V346; 由 ProjectFlatPricingValidator 委托) */
public final class ProjectFlatPricingRowSupport {

    private ProjectFlatPricingRowSupport() {
    }

    public static List<RowPlan> normalizeRows(List<ProjectSaveRequest.PricingRow> rows,
            Map<String, List<String>> stageMap, List<String> csNames, PrjDictRefMapper dictRefMapper) {
        Set<String> types = PricingConfigSupport.dictValues(dictRefMapper,
                ProjectConstants.DICT_TYPE_DATA_TYPE);
        Set<String> units = PricingConfigSupport.dictValues(dictRefMapper, ProjectConstants.DICT_TYPE_UNIT);
        Set<String> acceptStages = PricingConfigSupport.dictValues(dictRefMapper,
                ProjectConstants.DICT_TYPE_ACCEPT_STAGE);
        Map<String, Set<String>> blockKeys = new LinkedHashMap<>();
        Map<String, String> csNameByCs = csNameIndex(stageMap, csNames);
        List<RowPlan> out = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            ProjectSaveRequest.PricingRow row = rows.get(i);
            String cs = OaTexts.trim(row.customerStage());
            if (!stageMap.containsKey(cs)) {
                throw ProjectErrorCode.PRICING_ROW_STAGE_BAD.of(cs);
            }
            int lineNo = i + 1;
            assertTexts(lineNo, row.type(), row.unit(), types, units);
            assertRowUnique(blockKeys, cs, row);
            List<StagePlan> stages = normalizeStages(lineNo, row, acceptStages, types, units);
            String csName = csNameByCs.get(cs);
            out.add(new RowPlan(OaTexts.trim(row.id()), cs, csName,
                    OaTexts.trim(row.type()), OaTexts.trim(row.unit()),
                    OaTexts.blankToNull(row.queue()), row.ar(),
                    row.est() == null ? 0 : row.est(), row.people(), OaTexts.blankToNull(row.remark()),
                    stages, row.disabled()));
        }
        return out;
    }

    /** 类型/单位必填 + 字典值域 (客户行与执行明细同判据; lineNo = 客户计价行序, 报错定位到行) */
    private static void assertTexts(int lineNo, String type, String unit, Set<String> types,
            Set<String> units) {
        List<String> missing = new ArrayList<>();
        if (!OaTexts.hasText(type)) {
            missing.add(ProjectConstants.LABEL_LINE_TYPE);
        }
        if (!OaTexts.hasText(unit)) {
            missing.add(ProjectConstants.LABEL_LINE_UNIT);
        }
        if (!missing.isEmpty()) {
            throw ProjectErrorCode.PRICING_LINE_INCOMPLETE.of(lineNo,
                    String.join(ProjectConstants.SEP_DUNHAO, missing));
        }
        ProjectPricingLineSupport.assertInDict(types, type, lineNo, ProjectConstants.LABEL_LINE_TYPE);
        ProjectPricingLineSupport.assertInDict(units, unit, lineNo, ProjectConstants.LABEL_LINE_UNIT);
    }

    /** 客户环节 id → 名称 (stageMap 键与 csNames 同序; 整批只建一次) */
    private static Map<String, String> csNameIndex(Map<String, List<String>> stageMap,
            List<String> csNames) {
        Map<String, String> out = new LinkedHashMap<>();
        List<String> csKeys = new ArrayList<>(stageMap.keySet());
        for (int i = 0; i < csKeys.size(); i++) {
            out.put(csKeys.get(i), OaTexts.text(csNames.get(i)));
        }
        return out;
    }

    private static void assertRowUnique(Map<String, Set<String>> blockKeys, String cs,
            ProjectSaveRequest.PricingRow row) {
        String key = dimKey(row.type(), row.unit(), row.queue(), row.remark());
        Set<String> seen = blockKeys.computeIfAbsent(cs, k -> new LinkedHashSet<>());
        if (!seen.add(key)) {
            throw ProjectErrorCode.COMBO_DUP.of(key);
        }
    }

    private static List<StagePlan> normalizeStages(int lineNo, ProjectSaveRequest.PricingRow row,
            Set<String> acceptStages, Set<String> types, Set<String> units) {
        Map<String, List<ProjectSaveRequest.PricingDetailInput>> byStage = row.stages() != null
                ? collectNewStages(row, acceptStages) : collectLegacyStages(row, acceptStages);
        List<StagePlan> out = new ArrayList<>();
        for (Map.Entry<String, List<ProjectSaveRequest.PricingDetailInput>> entry : byStage.entrySet()) {
            List<DetailPlan> details = normalizeDetails(lineNo, entry.getValue(), types, units);
            if (!details.isEmpty()) {
                out.add(new StagePlan(entry.getKey(), details));
            }
        }
        return out;
    }

    private static Map<String, List<ProjectSaveRequest.PricingDetailInput>> collectNewStages(
            ProjectSaveRequest.PricingRow row, Set<String> acceptStages) {
        Map<String, List<ProjectSaveRequest.PricingDetailInput>> byStage = new LinkedHashMap<>();
        for (ProjectSaveRequest.PricingStageInput input : row.stages()) {
            if (input == null) {
                continue;
            }
            String stage = checkedStage(input.stage(), acceptStages);
            if (byStage.containsKey(stage)) {
                throw ProjectErrorCode.COMBO_DUP.of(stage);
            }
            byStage.put(stage, input.details() == null ? List.of() : input.details());
        }
        return byStage;
    }

    private static Map<String, List<ProjectSaveRequest.PricingDetailInput>> collectLegacyStages(
            ProjectSaveRequest.PricingRow row, Set<String> acceptStages) {
        Map<String, List<ProjectSaveRequest.PricingDetailInput>> byStage = new LinkedHashMap<>();
        for (ProjectSaveRequest.StagePrice price : safePrices(row.stagePrices())) {
            if (price == null) {
                continue;
            }
            String stage = checkedStage(price.stage(), acceptStages);
            if (byStage.containsKey(stage)) {
                throw ProjectErrorCode.COMBO_DUP.of(stage);
            }
            byStage.put(stage, List.of(legacyDetail(row, price)));
        }
        return byStage;
    }

    /** 执行环节须非空且在全局 acceptStage 字典内 (字典空放行, 同 PRJ-0055/PRJ-0030 口径) */
    private static String checkedStage(String raw, Set<String> acceptStages) {
        String stage = OaTexts.trim(raw);
        if (!OaTexts.hasText(stage)) {
            throw ProjectErrorCode.CUSTOMER_STAGE_STAGES_BAD.of(stage);
        }
        if (!acceptStages.isEmpty() && !acceptStages.contains(stage)) {
            throw ProjectErrorCode.CUSTOMER_STAGE_STAGES_BAD.of(stage);
        }
        return stage;
    }

    private static ProjectSaveRequest.PricingDetailInput legacyDetail(ProjectSaveRequest.PricingRow row,
            ProjectSaveRequest.StagePrice price) {
        Object ap = price == null ? null : price.ap();
        Object doneManual = price == null || price.doneManual() == null ? 0 : price.doneManual();
        String comboId = price == null ? null : price.comboId();
        return new ProjectSaveRequest.PricingDetailInput(comboId, comboId, row.type(), row.unit(),
                row.queue(), row.remark(), ap, doneManual, null, null);
    }

    private static List<ProjectSaveRequest.StagePrice> safePrices(
            List<ProjectSaveRequest.StagePrice> prices) {
        return prices == null ? List.of() : prices;
    }

    private static List<DetailPlan> normalizeDetails(int lineNo,
            List<ProjectSaveRequest.PricingDetailInput> inputs,
            Set<String> types, Set<String> units) {
        List<DetailPlan> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (ProjectSaveRequest.PricingDetailInput input : inputs) {
            if (input == null) {
                continue;
            }
            assertTexts(lineNo, input.type(), input.unit(), types, units);
            String key = dimKey(input.type(), input.unit(), input.queue(), input.remark());
            if (!seen.add(key)) {
                throw ProjectErrorCode.COMBO_DUP.of(key);
            }
            String id = OaTexts.hasText(input.id()) ? input.id() : input.comboId();
            out.add(new DetailPlan(OaTexts.trim(id), OaTexts.trim(input.type()), OaTexts.trim(input.unit()),
                    OaTexts.blankToNull(input.queue()), OaTexts.blankToNull(input.remark()),
                    input.ap(), input.doneManual() == null ? 0 : input.doneManual(), input.baseDone(),
                    input.disabled()));
        }
        return out;
    }

    private static String dimKey(String type, String unit, String queue, String remark) {
        return String.join(ProjectConstants.SEP_BAR, OaTexts.trim(type), OaTexts.trim(unit),
                OaTexts.trim(queue), OaTexts.trim(remark));
    }

    /** 实际配置的执行环节并集 (去重保序; 项目 acceptance_stages 仅反映实际配置, 不按预设补齐) */
    public static List<String> configuredStages(List<RowPlan> rows) {
        List<String> out = new ArrayList<>();
        for (RowPlan row : rows) {
            for (StagePlan stage : row.stages()) {
                if (!out.contains(stage.stage())) {
                    out.add(stage.stage());
                }
            }
        }
        return out;
    }
}
