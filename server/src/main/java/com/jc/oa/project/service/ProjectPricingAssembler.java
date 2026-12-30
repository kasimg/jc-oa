package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.dto.ProjectPartyView;
import com.jc.oa.project.dto.ProjectPricingDetailView;
import com.jc.oa.project.dto.ProjectPricingLineView;
import com.jc.oa.project.dto.ProjectPricingRowView;
import com.jc.oa.project.dto.ProjectPricingStageView;
import com.jc.oa.project.dto.ProjectPricingTierView;
import com.jc.oa.project.dto.ProjectPricingTreeView;
import com.jc.oa.project.entity.PrjComboTemplateEntity;
import com.jc.oa.project.entity.PrjCustomerPricingEntity;
import com.jc.oa.project.entity.PrjCustomerStageEntity;
import com.jc.oa.project.entity.PrjPricingBaseEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjBaseRefMapper;
import com.jc.oa.project.mapper.PrjComboTemplateMapper;
import com.jc.oa.project.mapper.PrjCustomerPricingMapper;
import com.jc.oa.project.mapper.PrjCustomerStageMapper;
import com.jc.oa.project.mapper.PrjPricingBaseMapper;
import com.jc.oa.project.mapper.PrjPricingLineMapper;
import com.jc.oa.project.mapper.PrjSettleRefMapper;
import com.jc.oa.project.mapper.PrjSupplierRefMapper;
import com.jc.oa.project.mapping.PricingConfigMapping;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.support.PricingComboSupport;
import com.jc.oa.project.service.support.ProjectPricingBaseMountSupport;
import com.jc.oa.project.service.support.ProjectPricingLegacySupport;
import com.jc.oa.project.service.support.ProjectPricingBaseMountSupport.BaseMountIndex;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.LockSnapshot;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.RowLock;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 双侧独立计价读装配 (V346/ADR 0011): 客户计价行 → 执行环节 → 执行计价明细;
 * 统一消费 {@link ProjectPricingLockSupport} 下发客户行/执行明细/供应商挂载行锁定态与 supAccount。
 */
@Component
@RequiredArgsConstructor
public class ProjectPricingAssembler {

    private final PrjPricingLineMapper lineMapper;
    private final PrjComboTemplateMapper templateMapper;
    private final PrjCustomerStageMapper stageMapper;
    private final PrjCustomerPricingMapper customerPricingMapper;
    private final PrjSettleRefMapper settleRefMapper;
    private final PrjSupplierRefMapper supplierRefMapper;
    private final PrjPricingBaseMapper pricingBaseMapper;
    private final PrjBaseRefMapper baseRefMapper;

    /** 装配三层树 + 平铺双侧视图 + legacy 投影; pricing = 项目全部 prj_pricing 行 (含供应商挂载行) */
    public ProjectPricingTreeView assemble(long projectId, PrjProjectEntity project,
            List<PrjPricingEntity> pricing) {
        List<PrjPricingLineEntity> lineRows = lineMapper.selectList(Wrappers.<PrjPricingLineEntity>lambdaQuery()
                .eq(PrjPricingLineEntity::getProjectId, projectId)
                .orderByAsc(PrjPricingLineEntity::getSortNo).orderByAsc(PrjPricingLineEntity::getId));
        List<PrjCustomerPricingEntity> customerRows = customerPricingMapper.selectList(
                Wrappers.<PrjCustomerPricingEntity>lambdaQuery()
                        .eq(PrjCustomerPricingEntity::getProjectId, projectId)
                        .orderByAsc(PrjCustomerPricingEntity::getSortNo)
                        .orderByAsc(PrjCustomerPricingEntity::getId));
        List<PrjPricingBaseEntity> baseRows = pricingBaseMapper.selectList(
                Wrappers.<PrjPricingBaseEntity>lambdaQuery()
                        .eq(PrjPricingBaseEntity::getProjectId, projectId)
                        .orderByAsc(PrjPricingBaseEntity::getSortNo)
                        .orderByAsc(PrjPricingBaseEntity::getId));
        Map<Long, String> templateNames = templateNames();
        List<PrjPricingEntity> combos = combosOf(pricing);
        List<PrjPricingEntity> mounts = mountsOf(pricing);
        LockSnapshot snapshot = LockSnapshot.load(projectId, mounts, baseRows, settleRefMapper,
                supplierRefMapper, baseRefMapper, java.util.Set.of(), java.util.Set.of());
        if (!customerRows.isEmpty()) {
            return assembleSplit(project, customerRows, lineRows, combos, mounts, baseRows,
                    templateNames, snapshot);
        }
        return ProjectPricingLegacySupport.assembleLegacy(project, lineRows, combos, mounts,
                templateNames, stageToCs(project), snapshot);
    }

    // ---------------------------------------------------------------- 新模型装配

    private ProjectPricingTreeView assembleSplit(PrjProjectEntity project,
            List<PrjCustomerPricingEntity> customerRows, List<PrjPricingLineEntity> lineRows,
            List<PrjPricingEntity> combos, List<PrjPricingEntity> mounts,
            List<PrjPricingBaseEntity> baseRows, Map<Long, String> templateNames, LockSnapshot snapshot) {
        Map<Long, PrjCustomerStageEntity> stageDict = stageDict();
        Map<Long, List<PrjPricingLineEntity>> linesByCp = new LinkedHashMap<>();
        Map<Long, String> stageByLineId = new LinkedHashMap<>();
        for (PrjPricingLineEntity line : lineRows) {
            if (line.getId() != null) {
                stageByLineId.put(line.getId(), OaTexts.text(line.getStage()));
            }
            if (line.getCustomerPricingId() != null) {
                linesByCp.computeIfAbsent(line.getCustomerPricingId(), k -> new ArrayList<>()).add(line);
            }
        }
        ProjectPricingLegacySupport.GroupIndex index = ProjectPricingLegacySupport.index(combos);
        Map<Long, List<PrjPricingEntity>> combosByLine = index.byLine;
        SplitParts parts = new SplitParts(stageDict, templateNames, stageByLineId, snapshot,
                ProjectPricingBaseMountSupport.baseMountsByDetail(baseRows, baseRefMapper));
        List<ProjectPricingRowView> pricingRows = new ArrayList<>();
        List<ProjectPricingLineView> legacy = new ArrayList<>();
        List<ProjectPricingTierView> tierLines = new ArrayList<>();
        List<Long> tierLineIds = new ArrayList<>();
        for (PrjCustomerPricingEntity cp : customerRows) {
            appendRow(cp, linesByCp.getOrDefault(cp.getId(), List.of()), combosByLine,
                    index.byCpStage.getOrDefault(cp.getId(), Map.of()), parts, pricingRows, legacy,
                    tierLines, tierLineIds);
        }
        appendLooseLines(lineRows, combosByLine, parts, legacy, tierLines, tierLineIds);
        List<ProjectPartyView> parties = ProjectPricingLegacySupport.parties(mounts, combos,
                ProjectMapping.outPrice(project.getArPrice()), snapshot);
        return new ProjectPricingTreeView(tierLines, pricingRows, legacy, parties);
    }

    private void appendRow(PrjCustomerPricingEntity cp, List<PrjPricingLineEntity> cpLines,
            Map<Long, List<PrjPricingEntity>> combosByLine,
            Map<String, List<PrjPricingEntity>> byStage,
            SplitParts parts, List<ProjectPricingRowView> pricingRows, List<ProjectPricingLineView> legacy,
            List<ProjectPricingTierView> tierLines, List<Long> tierLineIds) {
        List<ProjectPricingStageView> stages = new ArrayList<>();
        List<PrjPricingEntity> childDetails = new ArrayList<>();
        if (!cpLines.isEmpty()) {
            for (PrjPricingLineEntity line : cpLines) {
                List<PrjPricingEntity> children = combosByLine.getOrDefault(line.getId(), List.of());
                childDetails.addAll(filterOwned(children, cp.getId()));
                stages.add(stageView(cp, line.getStage(), children, parts));
                legacy.addAll(ProjectPricingLegacySupport.legacyRows(cp, line.getStage(), children));
                tierLines.add(ProjectPricingLegacySupport.tierView(line, children, parts.templateNames));
                tierLineIds.add(line.getId());
            }
        } else {
            for (Map.Entry<String, List<PrjPricingEntity>> e : byStage.entrySet()) {
                childDetails.addAll(filterOwned(e.getValue(), cp.getId()));
                stages.add(stageView(cp, e.getKey(), e.getValue(), parts));
                legacy.addAll(ProjectPricingLegacySupport.legacyRows(cp, e.getKey(), e.getValue()));
            }
        }
        RowLock rowLock = parts.snapshot.customerRowLock(cp, childDetails, parts.stageByLineId);
        boolean rowDisabled = Boolean.TRUE.equals(cp.getDisabled());
        pricingRows.add(new ProjectPricingRowView(String.valueOf(cp.getId()),
                String.valueOf(cp.getId()), cp.getCustomerStageId() == null ? "" : String.valueOf(cp.getCustomerStageId()),
                stageName(cp.getCustomerStageId(), parts.stageDict),
                OaTexts.text(cp.getDataType()), OaTexts.text(cp.getUnit()),
                OaTexts.blankToNull(cp.getQueue()), ProjectMapping.outPrice(cp.getArPrice()),
                ProjectMapping.outNum(cp.getEstQty()),
                cp.getSupplierHeadcount() == null ? 0 : cp.getSupplierHeadcount(),
                OaTexts.blankToNull(cp.getRemark()), stages,
                rowLock.keyLocked(), rowLock.keyLockReasons(),
                rowLock.deleteLocked(), rowLock.deleteLockReasons(),
                rowDisabled, !rowDisabled));
    }

    private static List<PrjPricingEntity> filterOwned(List<PrjPricingEntity> children, Long cpId) {
        List<PrjPricingEntity> out = new ArrayList<>();
        for (PrjPricingEntity c : children) {
            if (c.getCustomerPricingId() == null || c.getCustomerPricingId().equals(cpId)) {
                out.add(c);
            }
        }
        return out;
    }

    private void appendLooseLines(List<PrjPricingLineEntity> lineRows,
            Map<Long, List<PrjPricingEntity>> combosByLine, SplitParts parts,
            List<ProjectPricingLineView> legacy, List<ProjectPricingTierView> tierLines,
            List<Long> tierLineIds) {
        for (PrjPricingLineEntity line : lineRows) {
            if (tierLineIds.contains(line.getId()) || line.getCustomerPricingId() != null) {
                continue;
            }
            List<PrjPricingEntity> children = combosByLine.getOrDefault(line.getId(), List.of());
            tierLines.add(ProjectPricingLegacySupport.tierView(line, children, parts.templateNames));
            for (PrjPricingEntity combo : children) {
                legacy.add(ProjectPricingLegacySupport.legacyRow(combo, OaTexts.text(line.getStage()), null));
            }
        }
    }

    private static final class SplitParts {
        private final Map<Long, PrjCustomerStageEntity> stageDict;
        private final Map<Long, String> templateNames;
        private final Map<Long, String> stageByLineId;
        private final LockSnapshot snapshot;
        private final BaseMountIndex baseMountIndex;

        SplitParts(Map<Long, PrjCustomerStageEntity> stageDict, Map<Long, String> templateNames,
                Map<Long, String> stageByLineId, LockSnapshot snapshot,
                BaseMountIndex baseMountIndex) {
            this.stageDict = stageDict;
            this.templateNames = templateNames;
            this.stageByLineId = stageByLineId;
            this.snapshot = snapshot;
            this.baseMountIndex = baseMountIndex;
        }
    }

    private ProjectPricingStageView stageView(PrjCustomerPricingEntity cp, String stage,
            List<PrjPricingEntity> children, SplitParts parts) {
        List<ProjectPricingDetailView> details = new ArrayList<>();
        boolean rowDisabled = Boolean.TRUE.equals(cp.getDisabled());
        for (PrjPricingEntity combo : children) {
            if (combo.getCustomerPricingId() != null && !combo.getCustomerPricingId().equals(cp.getId())) {
                continue;
            }
            details.add(ProjectPricingBaseMountSupport.detailView(combo, stage, cp.getId(), parts.snapshot,
                    rowDisabled, parts.baseMountIndex.ofDetail(combo.getId())));
        }
        return new ProjectPricingStageView(OaTexts.text(stage),
                details.isEmpty() ? null : details.get(0).comboId(),
                details.isEmpty() ? null : details.get(0).ap(),
                details.isEmpty() ? null : details.get(0).baseDone(),
                details.isEmpty() ? null : details.get(0).doneManual(),
                details.isEmpty() ? null : details.get(0).done(),
                details);
    }

    private Map<Long, PrjCustomerStageEntity> stageDict() {
        Map<Long, PrjCustomerStageEntity> out = new LinkedHashMap<>();
        for (PrjCustomerStageEntity row : stageMapper.selectList(
                Wrappers.<PrjCustomerStageEntity>lambdaQuery())) {
            out.put(row.getId(), row);
        }
        return out;
    }

    private static String stageName(Long csId, Map<Long, PrjCustomerStageEntity> dict) {
        PrjCustomerStageEntity row = csId == null ? null : dict.get(csId);
        return row == null ? "" : OaTexts.text(row.getName());
    }

    // ---------------------------------------------------------------- 旧模型回退 (无客户计价行)

    private Map<String, String> stageToCs(PrjProjectEntity project) {
        List<String> ids = ProjectPricingSupport.customerStageIds(project.getCustomerStageIds(),
                project.getCustomerStageId());
        Map<String, String> out = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        Map<Long, PrjCustomerStageEntity> byId = stageDict();
        for (String id : ids) {
            PrjCustomerStageEntity row = byId.get(PricingComboSupport.parseId(id));
            if (row == null) {
                continue;
            }
            for (String stage : PricingConfigMapping.stringList(row.getStages())) {
                out.putIfAbsent(stage, String.valueOf(row.getId()));
            }
        }
        return out;
    }

    private Map<Long, String> templateNames() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (PrjComboTemplateEntity t : templateMapper.selectList(Wrappers.<PrjComboTemplateEntity>lambdaQuery())) {
            out.put(t.getId(), OaTexts.text(t.getName()));
        }
        return out;
    }

    private static List<PrjPricingEntity> combosOf(List<PrjPricingEntity> pricing) {
        return pricing.stream().filter(r -> r.getSupplierId() == null).toList();
    }

    private static List<PrjPricingEntity> mountsOf(List<PrjPricingEntity> pricing) {
        return pricing.stream().filter(r -> r.getSupplierId() != null).toList();
    }
}
