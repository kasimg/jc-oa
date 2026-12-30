package com.jc.oa.project.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.dto.ProjectItemView;
import com.jc.oa.project.dto.ProjectPartyView;
import com.jc.oa.project.dto.ProjectPricingComboView;
import com.jc.oa.project.dto.ProjectPricingLineView;
import com.jc.oa.project.dto.ProjectPricingRowView;
import com.jc.oa.project.dto.ProjectPricingTierView;
import com.jc.oa.project.dto.ProjectPricingTreeView;
import com.jc.oa.project.entity.PrjCustomerPricingEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapping.PricingConfigMapping;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.LockSnapshot;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.UnmountLock;
import com.jc.oa.project.service.support.ProjectPricingRowSupport;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 旧三层计价模型读装配与 legacy 投影 (V346 兼容; 由 ProjectPricingAssembler 委托) */
public final class ProjectPricingLegacySupport {

    private ProjectPricingLegacySupport() {
    }

    public static ProjectPricingTierView tierView(PrjPricingLineEntity line,
            List<PrjPricingEntity> combos, Map<Long, String> templateNames) {
        List<ProjectPricingComboView> views = new ArrayList<>();
        BigDecimal doneSum = BigDecimal.ZERO;
        for (PrjPricingEntity combo : combos) {
            BigDecimal done = ProjectMapping.comboDone(combo.getBaseDone(), combo.getDoneManual());
            doneSum = doneSum.add(done);
            views.add(new ProjectPricingComboView(String.valueOf(combo.getId()),
                    PricingConfigMapping.parseVals(combo.getFactorVals()),
                    ProjectMapping.outNum(combo.getEstQty()), ProjectMapping.outPrice(combo.getApPrice()),
                    ProjectMapping.outNum(combo.getBaseDone()), ProjectMapping.outNum(combo.getDoneManual()),
                    ProjectMapping.outNum(done), combo.getSortNo() == null ? 0 : combo.getSortNo(),
                    OaTexts.blankToNull(combo.getRemark()), OaTexts.blankToNull(combo.getQueue())));
        }
        Long templateId = line.getTemplateId();
        return new ProjectPricingTierView(String.valueOf(line.getId()), OaTexts.text(line.getStage()),
                templateId == null ? null : String.valueOf(templateId),
                templateId == null ? null : templateNames.get(templateId),
                line.getSortNo() == null ? 0 : line.getSortNo(), ProjectMapping.outNum(doneSum), views);
    }

    public static List<ProjectPricingLineView> legacyRows(PrjCustomerPricingEntity cp,
            String stage, List<PrjPricingEntity> children) {
        List<ProjectPricingLineView> out = new ArrayList<>();
        for (PrjPricingEntity combo : children) {
            if (combo.getCustomerPricingId() != null && !combo.getCustomerPricingId().equals(cp.getId())) {
                continue;
            }
            out.add(new ProjectPricingLineView(ProjectMapping.outNum(cp.getEstQty()),
                    OaTexts.text(cp.getDataType()), OaTexts.text(cp.getUnit()), OaTexts.text(stage),
                    cp.getSupplierHeadcount() == null ? 0 : cp.getSupplierHeadcount(), null,
                    ProjectMapping.outPrice(cp.getArPrice()),
                    ProjectMapping.outNum(ProjectMapping.comboDone(combo.getBaseDone(),
                            combo.getDoneManual())),
                    OaTexts.blankToNull(cp.getRemark())));
        }
        return out;
    }


    /** 组合行索引 (公共字段避免 service 包 public 方法返回 Map 触发 ArchUnit) */
    public static final class GroupIndex {
        public final Map<Long, List<PrjPricingEntity>> byLine;
        public final Map<Long, Map<String, List<PrjPricingEntity>>> byCpStage;

        private GroupIndex(Map<Long, List<PrjPricingEntity>> byLine,
                Map<Long, Map<String, List<PrjPricingEntity>>> byCpStage) {
            this.byLine = byLine;
            this.byCpStage = byCpStage;
        }
    }

    public static GroupIndex index(List<PrjPricingEntity> combos) {
        Map<Long, List<PrjPricingEntity>> byLine = new LinkedHashMap<>();
        Map<Long, Map<String, List<PrjPricingEntity>>> byCpStage = new LinkedHashMap<>();
        for (PrjPricingEntity c : combos) {
            byLine.computeIfAbsent(c.getParentLineId(), k -> new ArrayList<>()).add(c);
            if (c.getCustomerPricingId() != null) {
                byCpStage.computeIfAbsent(c.getCustomerPricingId(), k -> new LinkedHashMap<>())
                        .computeIfAbsent(OaTexts.text(c.getStage()), k -> new ArrayList<>()).add(c);
            }
        }
        return new GroupIndex(byLine, byCpStage);
    }

    public static ProjectPricingTreeView assembleLegacy(PrjProjectEntity project,
            List<PrjPricingLineEntity> lineRows, List<PrjPricingEntity> combos,
            List<PrjPricingEntity> mounts, Map<Long, String> templateNames,
            Map<String, String> stageToCs, LockSnapshot snapshot) {
        Map<Long, List<PrjPricingEntity>> byLine = index(combos).byLine;
        Object ar = ProjectMapping.outPrice(project.getArPrice());
        List<ProjectPricingTierView> lines = new ArrayList<>();
        List<ProjectPricingLineView> legacy = new ArrayList<>();
        List<Long> lineIds = new ArrayList<>();
        for (PrjPricingLineEntity line : lineRows) {
            lineIds.add(line.getId());
            List<PrjPricingEntity> children = byLine.get(line.getId());
            lines.add(tierView(line, children == null ? List.of() : children, templateNames));
            if (children != null) {
                for (PrjPricingEntity combo : children) {
                    legacy.add(legacyRow(combo, OaTexts.text(line.getStage()), null));
                }
            }
        }
        for (Map.Entry<Long, List<PrjPricingEntity>> entry : byLine.entrySet()) {
            if (lineIds.contains(entry.getKey())) {
                continue;
            }
            for (PrjPricingEntity combo : entry.getValue()) {
                legacy.add(legacyRow(combo, OaTexts.text(combo.getStage()), null));
            }
        }
        List<ProjectPricingRowView> pricingRows =
                ProjectPricingRowSupport.assemble(lineRows, byLine, stageToCs);
        return new ProjectPricingTreeView(lines, pricingRows, legacy, parties(mounts, combos, ar, snapshot));
    }

    public static ProjectPricingLineView legacyRow(PrjPricingEntity combo, String stage, Long cpId) {
        return new ProjectPricingLineView(ProjectMapping.outNum(combo.getEstQty()),
                OaTexts.text(combo.getDataType()), OaTexts.text(combo.getUnit()), OaTexts.text(stage),
                combo.getSupplierHeadcount() == null ? 0 : combo.getSupplierHeadcount(), null,
                ProjectMapping.outPrice(combo.getArPrice()),
                ProjectMapping.outNum(ProjectMapping.comboDone(combo.getBaseDone(), combo.getDoneManual())),
                OaTexts.blankToNull(combo.getRemark()));
    }


    public static List<ProjectPartyView> parties(List<PrjPricingEntity> mounts, List<PrjPricingEntity> combos,
            Object ar, LockSnapshot snapshot) {
        Map<Long, List<PrjPricingEntity>> grouped = new LinkedHashMap<>();
        for (PrjPricingEntity r : mounts) {
            grouped.computeIfAbsent(r.getSupplierId(), k -> new ArrayList<>()).add(r);
        }
        List<ProjectPartyView> out = new ArrayList<>();
        for (Map.Entry<Long, List<PrjPricingEntity>> entry : grouped.entrySet()) {
            List<ProjectItemView> items = new ArrayList<>();
            for (PrjPricingEntity mount : entry.getValue()) {
                items.add(itemRow(mount, comboOf(mount, combos), ar, snapshot));
            }
            out.add(new ProjectPartyView(ProjectMapping.supNo(entry.getKey()), items,
                    snapshot.hasPortalAccount(entry.getKey())));
        }
        return out;
    }


    public static PrjPricingEntity comboOf(PrjPricingEntity mount, List<PrjPricingEntity> combos) {
        if (mount.getCombinationRowId() != null) {
            for (PrjPricingEntity c : combos) {
                if (mount.getCombinationRowId().equals(c.getId())) {
                    return c;
                }
            }
        }
        String key = ProjectPricingSupport.rowKey(mount);
        for (PrjPricingEntity c : combos) {
            if (ProjectPricingSupport.rowKey(c).equals(key)) {
                return c;
            }
        }
        return null;
    }

    public static ProjectItemView itemRow(PrjPricingEntity r, PrjPricingEntity combo, Object ar,
            LockSnapshot snapshot) {
        Long comboId = combo != null ? combo.getId() : r.getCombinationRowId();
        UnmountLock lock = snapshot.unmountLock(r.getSupplierId(), comboId);
        return new ProjectItemView(
                OaTexts.text(comboText(combo, PrjPricingEntity::getDataType, r.getDataType())),
                OaTexts.text(comboText(combo, PrjPricingEntity::getUnit, r.getUnit())),
                OaTexts.text(comboText(combo, PrjPricingEntity::getStage, r.getStage())),
                ProjectMapping.outPrice(r.getApPrice()), arOut(combo, ar),
                ProjectMapping.outNum(doneOf(combo)), ProjectMapping.outNum(baseDoneOf(combo)),
                r.getSupplierHeadcount() == null ? 0 : r.getSupplierHeadcount(),
                ProjectMapping.rangeRows(r.getRanges()), List.of(), List.of(), List.of(),
                comboIdOf(combo), lock.unmountLocked(), lock.unmountLockReasons());
    }

    private static String comboText(PrjPricingEntity combo,
            java.util.function.Function<PrjPricingEntity, String> getter, String fallback) {
        return OaTexts.firstNonBlank(combo == null ? null : getter.apply(combo), OaTexts.text(fallback));
    }

    private static Object arOut(PrjPricingEntity combo, Object ar) {
        return combo != null && combo.getCustomerPricingId() != null ? null : ar;
    }

    private static BigDecimal doneOf(PrjPricingEntity combo) {
        return combo == null ? BigDecimal.ZERO
                : ProjectMapping.comboDone(combo.getBaseDone(), combo.getDoneManual());
    }

    private static BigDecimal baseDoneOf(PrjPricingEntity combo) {
        return combo == null ? BigDecimal.ZERO : OaTexts.nvl(combo.getBaseDone());
    }

    private static String comboIdOf(PrjPricingEntity combo) {
        return combo == null ? null : String.valueOf(combo.getId());
    }

}
