package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.PrjCustomerStageEntity;
import com.jc.oa.project.entity.PrjCustomerPricingEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.mapper.PrjComboTemplateMapper;
import com.jc.oa.project.mapper.PrjCustomerStageMapper;
import com.jc.oa.project.mapper.PrjDictRefMapper;
import com.jc.oa.project.mapper.PrjPricingLineMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapping.PricingConfigMapping;
import com.jc.oa.project.service.support.PricingComboSupport;
import com.jc.oa.project.service.support.ProjectFlatPricingRowSupport;
import com.jc.oa.project.service.support.ProjectLegacyPricingSupport;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

/**
 * 平铺双侧计价写链校验器 (V346): 多客户环节必选/存在/执行环节全局唯一 (选中间不重叠) +
 * 客户计价行必填/字典/同客户环节 4 元组判重 + 每个执行环节至少一条执行计价明细 +
 * 执行明细独立 4 元组判重 (同一客户计价行的同一执行环节内) + 旧自定义模板项目拒 (PRJ-0062)。
 * 规则块外置单源, 主服务一行调用即可拿到解析结果 {@link FlatPlan}。
 */
@Component
@RequiredArgsConstructor
public class ProjectFlatPricingValidator {

    private final PrjCustomerStageMapper stageMapper;
    private final PrjPricingLineMapper lineMapper;
    private final PrjPricingMapper pricingMapper;
    private final PrjDictRefMapper dictRefMapper;
    private final PrjComboTemplateMapper templateMapper;

    /** 归一后的执行计价明细输入 */
    public record DetailPlan(String id, String type, String unit, String queue, String remark,
            Object ap, Object doneManual, Object baseDone, Boolean disabled) {
    }

    /** 归一后的执行环节 (一个客户计价行下展开一个) */
    public record StagePlan(String stage, List<DetailPlan> details) {
    }

    /** 归一后的客户计价行 (含其下全部执行环节与执行计价明细) */
    public record RowPlan(String id, String customerStageId, String customerStageName, String type,
            String unit, String queue, Object ar, Object est, Integer people, String remark,
            List<StagePlan> stages, Boolean disabled) {
    }

    /** 平铺解析结果: 块序 ids/names、执行环节并集 (去重保序)、客户环节→执行环节、归一客户计价行、默认模板、首行 AR */
    static final class FlatPlan {
        final List<String> customerStageIds;
        final List<String> customerStageNames;
        final List<String> stages;
        final Map<String, List<String>> stageListByCs;
        final List<RowPlan> rows;
        final Long defaultTemplateId;
        final Object ar;

        FlatPlan(List<String> customerStageIds, List<String> customerStageNames,
                List<String> stages, Map<String, List<String>> stageListByCs,
                List<RowPlan> rows, Long defaultTemplateId, Object ar) {
            this.customerStageIds = customerStageIds;
            this.customerStageNames = customerStageNames;
            this.stages = stages;
            this.stageListByCs = stageListByCs;
            this.rows = rows;
            this.defaultTemplateId = defaultTemplateId;
            this.ar = ar;
        }

        Long firstStageId() {
            return PricingComboSupport.parseId(customerStageIds.get(0));
        }
    }

    /** 平铺请求解析 + 全量校验; 非平铺请求返回 null (老路径零触达) */
    public FlatPlan resolve(ProjectSaveRequest req, Long projectId) {
        if (!isFlat(req)) {
            return null;
        }
        if (CollectionUtils.isEmpty(req.customerStages())) {
            throw ProjectErrorCode.CUSTOMER_STAGE_REQUIRED.of();
        }
        List<String> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        Map<String, List<String>> stageMap = collectStages(req, ids, names);
        if (ids.isEmpty()) {
            throw ProjectErrorCode.CUSTOMER_STAGE_REQUIRED.of();
        }
        Long templateId = defaultTemplateId();
        assertFlatSupported(projectId, templateId);
        List<ProjectSaveRequest.PricingRow> rawRows =
                req.pricingRows() == null ? List.of() : req.pricingRows();
        List<RowPlan> rows = ProjectFlatPricingRowSupport.normalizeRows(rawRows, stageMap, names, dictRefMapper);
        return new FlatPlan(ids, names, ProjectFlatPricingRowSupport.unionStages(stageMap), stageMap, rows, templateId,
                rows.isEmpty() ? null : rows.get(0).ar());
    }

    /** 客户计价行 id 必存在 (更新时回传 id), 查无抛 PRICING_NOT_FOUND */
    PrjCustomerPricingEntity requireExistingRow(Long id, List<PrjCustomerPricingEntity> rows) {
        for (PrjCustomerPricingEntity row : rows) {
            if (id.equals(row.getId())) {
                return row;
            }
        }
        throw ProjectErrorCode.PRICING_NOT_FOUND.of();
    }

    private Map<String, List<String>> collectStages(ProjectSaveRequest req,
            List<String> ids, List<String> names) {
        Map<String, List<String>> stageMap = new LinkedHashMap<>();
        Map<String, String> seenStage = new LinkedHashMap<>();
        for (String raw : req.customerStages()) {
            if (!OaTexts.hasText(raw)) {
                continue;
            }
            appendBlock(stageOrThrow(raw), ids, names, stageMap, seenStage);
        }
        return stageMap;
    }

    /** 平铺判定: 带 customerStages 或 pricingRows 键即走平铺写链 (老计价字段忽略) */
    public static boolean isFlat(ProjectSaveRequest req) {
        return req.customerStages() != null || req.pricingRows() != null;
    }

    private PrjCustomerStageEntity stageOrThrow(String raw) {
        String text = OaTexts.trim(raw);
        Long id = PricingComboSupport.parseId(text);
        if (id == null) {
            throw ProjectErrorCode.CUSTOMER_STAGE_BAD.of(text);
        }
        PrjCustomerStageEntity row = stageMapper.selectById(id);
        if (row == null) {
            throw ProjectErrorCode.CUSTOMER_STAGE_MISSING.of(text);
        }
        return row;
    }

    private static void appendBlock(PrjCustomerStageEntity row, List<String> ids, List<String> names,
            Map<String, List<String>> stageMap, Map<String, String> seenStageOwner) {
        String id = String.valueOf(row.getId());
        String name = OaTexts.text(row.getName());
        List<String> stages = PricingConfigMapping.stringList(row.getStages());
        for (String stage : stages) {
            if (seenStageOwner.containsKey(stage)) {
                throw ProjectErrorCode.CUSTOMER_STAGE_STAGE_DUP.of(stage, seenStageOwner.get(stage));
            }
            seenStageOwner.put(stage, name);
        }
        ids.add(id);
        names.add(name);
        stageMap.put(id, stages);
    }

    private Long defaultTemplateId() {
        Long id = PricingComboSupport.parseId(ProjectLegacyPricingSupport.legacyTemplateId(templateMapper));
        if (id == null) {
            throw ProjectErrorCode.FLAT_FORMAT_UNSUPPORTED.of();
        }
        return id;
    }

    /** 项目含自定义模板/非默认因子组合行 → 旧平铺表单暂不支持 (PRJ-0062) */
    private void assertFlatSupported(Long projectId, Long defaultTemplateId) {
        if (projectId == null) {
            return;
        }
        for (PrjPricingLineEntity line : lineMapper.selectList(
                Wrappers.<PrjPricingLineEntity>lambdaQuery().eq(PrjPricingLineEntity::getProjectId, projectId))) {
            if (line.getTemplateId() != null && !line.getTemplateId().equals(defaultTemplateId)) {
                throw ProjectErrorCode.FLAT_FORMAT_UNSUPPORTED.of();
            }
        }
        for (PrjPricingEntity combo : pricingMapper.selectList(
                Wrappers.<PrjPricingEntity>lambdaQuery()
                        .eq(PrjPricingEntity::getProjectId, projectId)
                        .isNull(PrjPricingEntity::getSupplierId))) {
            if (hasCustomFactor(combo)) {
                throw ProjectErrorCode.FLAT_FORMAT_UNSUPPORTED.of();
            }
        }
    }

    private static boolean hasCustomFactor(PrjPricingEntity combo) {
        for (String key : PricingConfigMapping.parseVals(combo.getFactorVals()).keySet()) {
            if (!ProjectConstants.FACTOR_CODE_DATA_TYPE.equals(key)
                    && !ProjectConstants.FACTOR_CODE_UNIT.equals(key)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- 行/明细归一与校验


}
