package com.jc.oa.project.service.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.PrjComboTemplateEntity;
import com.jc.oa.project.mapper.PrjComboTemplateMapper;
import com.jc.oa.project.mapping.PricingConfigMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * legacy 平铺计价行 (type|unit|stage 三段) → 三层入参归一: 按 stage 分组为一级明细,
 * 行内 type/unit 落默认模板 (数据类型×单位) 的因子值; 老 done 冻累计入 baseDone。
 */
public final class ProjectLegacyPricingSupport {

    private ProjectLegacyPricingSupport() {
    }

    /** legacy 默认模板 id: 名 数据类型×单位 或因子集恰好 [data_type, unit] 的首个模板 */
    public static String legacyTemplateId(PrjComboTemplateMapper templateMapper) {
        List<PrjComboTemplateEntity> all = templateMapper.selectList(
                Wrappers.<PrjComboTemplateEntity>lambdaQuery().orderByAsc(PrjComboTemplateEntity::getId));
        for (PrjComboTemplateEntity t : all) {
            if (ProjectConstants.DEFAULT_TEMPLATE_NAME.equals(t.getName())) {
                return String.valueOf(t.getId());
            }
        }
        for (PrjComboTemplateEntity t : all) {
            List<String> codes = PricingConfigMapping.stringList(t.getFactorCodes());
            if (codes.size() == 2 && codes.contains(ProjectConstants.FACTOR_CODE_DATA_TYPE)
                    && codes.contains(ProjectConstants.FACTOR_CODE_UNIT)) {
                return String.valueOf(t.getId());
            }
        }
        return null;
    }

    /** legacy 行集 → 三层入参 (stage 分组保序; 同组行成为同级的二级组合行) */
    public static List<ProjectSaveRequest.PricingLine> toLines(List<ProjectSaveRequest.Line> rows,
            String templateId) {
        Map<String, List<ProjectSaveRequest.PricingCombo>> byStage = new LinkedHashMap<>();
        for (ProjectSaveRequest.Line r : rows) {
            Map<String, String> vals = new LinkedHashMap<>();
            vals.put(ProjectConstants.FACTOR_CODE_DATA_TYPE, OaTexts.text(r.type()));
            vals.put(ProjectConstants.FACTOR_CODE_UNIT, OaTexts.text(r.unit()));
            ProjectSaveRequest.PricingCombo combo = new ProjectSaveRequest.PricingCombo(null, vals,
                    r.est(), r.ap(), r.done(), BigDecimal.ZERO, null, r.remark(),
                    OaTexts.text(r.ar()), r.people() == null ? 0 : r.people(), null);
            byStage.computeIfAbsent(OaTexts.text(r.stage()), k -> new ArrayList<>()).add(combo);
        }
        List<ProjectSaveRequest.PricingLine> inputs = new ArrayList<>();
        for (Map.Entry<String, List<ProjectSaveRequest.PricingCombo>> e : byStage.entrySet()) {
            inputs.add(new ProjectSaveRequest.PricingLine(null, e.getKey(), templateId, null, e.getValue()));
        }
        return inputs;
    }
}
