package com.jc.oa.project.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectDetailBaseMountRequest;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.mapper.PrjBaseRefMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 执行计价明细挂载基地及参考价校验器 (ticket 03; 规则外置出 Service 符合 validate-external 闸).
 */
@Component
@RequiredArgsConstructor
public class ProjectBasePricingValidator {

    public record PlannedBaseMount(long baseId, String baseName, BigDecimal apPrice) {
    }

    private final PrjPricingMapper pricingMapper;
    private final PrjBaseRefMapper baseRefMapper;

    public PrjPricingEntity requireDetail(long projectId, String rawDetailId) {
        Long detailId = OaTexts.longOr(OaTexts.trim(rawDetailId), null);
        PrjPricingEntity detail = detailId == null ? null : pricingMapper.selectById(detailId);
        if (detail == null || !Long.valueOf(projectId).equals(detail.getProjectId())
                || detail.getSupplierId() != null) {
            throw ProjectErrorCode.PRICING_NOT_FOUND.of();
        }
        return detail;
    }

    public List<PlannedBaseMount> parseAndValidate(List<ProjectDetailBaseMountRequest.BaseItem> items,
            Set<Long> existingBaseIds) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        Set<Long> seen = new LinkedHashSet<>();
        List<PlannedBaseMount> out = new ArrayList<>(items.size());
        for (ProjectDetailBaseMountRequest.BaseItem item : items) {
            out.add(validateItem(item, seen, existingBaseIds));
        }
        return out;
    }

    private PlannedBaseMount validateItem(ProjectDetailBaseMountRequest.BaseItem item, Set<Long> seen,
            Set<Long> existingBaseIds) {
        long baseId = parseBaseId(item.baseId());
        PrjBaseRefMapper.BaseRef ref = baseRefMapper.findBase(baseId);
        String label = ref == null ? String.valueOf(baseId) : OaTexts.text(ref.name());
        if (!seen.add(baseId)) {
            throw ProjectErrorCode.BASE_MOUNT_DUP.of(label);
        }
        if (!existingBaseIds.contains(baseId) && !isMountable(ref)) {
            throw ProjectErrorCode.BASE_NOT_MOUNTABLE.of(label);
        }
        return new PlannedBaseMount(baseId, label, parseNonNegativePrice(item.ap()));
    }

    private static long parseBaseId(String raw) {
        Long id = OaTexts.longOr(OaTexts.trim(raw), null);
        if (id == null) {
            throw ProjectErrorCode.BASE_NOT_MOUNTABLE.of(OaTexts.text(raw));
        }
        return id;
    }

    private static boolean isMountable(PrjBaseRefMapper.BaseRef ref) {
        return ref != null
                && Integer.valueOf(ProjectConstants.BASE_STATUS_ENABLED).equals(ref.status())
                && Boolean.TRUE.equals(ref.operatingEnabled());
    }

    private static BigDecimal parseNonNegativePrice(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = OaTexts.trim(String.valueOf(raw));
        if (text.isEmpty()) {
            return null;
        }
        try {
            BigDecimal value = ProjectMapping.num(raw);
            if (value == null || value.signum() < 0) {
                throw ProjectErrorCode.BASE_PRICE_BAD.of();
            }
            return value;
        } catch (IllegalArgumentException e) {
            throw ProjectErrorCode.BASE_PRICE_BAD.of();
        }
    }
}
