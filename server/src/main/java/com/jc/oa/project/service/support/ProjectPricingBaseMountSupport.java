package com.jc.oa.project.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.dto.ProjectPricingBaseMountView;
import com.jc.oa.project.dto.ProjectPricingDetailView;
import com.jc.oa.project.entity.PrjPricingBaseEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.mapper.PrjBaseRefMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.DetailLock;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.LockSnapshot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 执行计价明细与挂载基地视图装配辅件 (由 ProjectPricingAssembler 委托, 控文件体积)。
 */
public final class ProjectPricingBaseMountSupport {

    /** 执行计价明细挂载基地索引 (规避 service 包公开方法直接返回 Map). */
    public static final class BaseMountIndex {
        private final Map<Long, List<ProjectPricingBaseMountView>> byDetail;

        BaseMountIndex(Map<Long, List<ProjectPricingBaseMountView>> byDetail) {
            this.byDetail = byDetail;
        }

        public List<ProjectPricingBaseMountView> ofDetail(Long detailId) {
            return detailId == null ? List.of() : byDetail.getOrDefault(detailId, List.of());
        }
    }

    private ProjectPricingBaseMountSupport() {
    }

    public static BaseMountIndex baseMountsByDetail(
            List<PrjPricingBaseEntity> baseRows, PrjBaseRefMapper baseRefMapper) {
        if (baseRows.isEmpty()) {
            return new BaseMountIndex(Map.of());
        }
        Map<Long, PrjBaseRefMapper.BaseRef> bases = new LinkedHashMap<>();
        for (PrjBaseRefMapper.BaseRef ref : baseRefMapper.allBases()) {
            bases.put(ref.id(), ref);
        }
        Map<Long, List<ProjectPricingBaseMountView>> out = new LinkedHashMap<>();
        for (PrjPricingBaseEntity row : baseRows) {
            if (row.getExecutionDetailId() == null || row.getBaseId() == null) {
                continue;
            }
            PrjBaseRefMapper.BaseRef ref = bases.get(row.getBaseId());
            String code = ref == null ? "" : OaTexts.text(ref.code());
            String name = ref == null ? "基地#" + row.getBaseId() : OaTexts.text(ref.name());
            out.computeIfAbsent(row.getExecutionDetailId(), k -> new ArrayList<>())
                    .add(new ProjectPricingBaseMountView(String.valueOf(row.getId()),
                            String.valueOf(row.getBaseId()), code, name,
                            ProjectMapping.outPrice(row.getApPrice())));
        }
        return new BaseMountIndex(out);
    }

    public static ProjectPricingDetailView detailView(PrjPricingEntity combo, String stage,
            Long cpId, LockSnapshot snapshot, boolean rowDisabled,
            List<ProjectPricingBaseMountView> baseMounts) {
        Long owner = combo.getCustomerPricingId() != null ? combo.getCustomerPricingId() : cpId;
        DetailLock lock = snapshot.detailLock(combo, stage);
        boolean detailDisabled = Boolean.TRUE.equals(combo.getDisabled());
        return new ProjectPricingDetailView(String.valueOf(combo.getId()), String.valueOf(combo.getId()),
                owner == null ? null : String.valueOf(owner), OaTexts.text(stage),
                OaTexts.text(combo.getDataType()), OaTexts.text(combo.getUnit()),
                OaTexts.blankToNull(combo.getQueue()), OaTexts.blankToNull(combo.getRemark()),
                ProjectMapping.outPrice(combo.getApPrice()),
                ProjectMapping.outNum(combo.getBaseDone()),
                ProjectMapping.outNum(combo.getDoneManual()),
                ProjectMapping.outNum(ProjectMapping.comboDone(combo.getBaseDone(), combo.getDoneManual())),
                lock.keyLocked(), lock.keyLockReasons(),
                lock.deleteLocked(), lock.deleteLockReasons(),
                lock.pricedSuppliers(), lock.mountedSuppliers(),
                detailDisabled, !rowDisabled && !detailDisabled,
                lock.pricedBases(), lock.mountedBases(), baseMounts);
    }
}
