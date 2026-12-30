package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.entity.BaseInternalSettlementLineEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingInternalSettleRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingInternalSettleRefMapper.MountedDetailRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingInternalSettleRefMapper.OperatingDailyQtyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingInternalSettleRefMapper.OperatingTaskKeyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.ProjectRow;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping.InternalSettleMountedDetailView;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping.ProjectOptionView;
import com.jc.oa.baseoperating.mapping.BaseOperatingMapping.BaseOptionView;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地内部结算参考量、任务数与挂载选项装配协作者（Java 侧汇总，无 SQL 聚合）。
 */
@Component
@RequiredArgsConstructor
public class BaseOperatingInternalSettleSupport {

    public record DetailKey(long projectId, long baseId, long detailId) {
    }

    private final BaseOperatingInternalSettleRefMapper refMapper;
    private final BaseOperatingBaseRefMapper baseRefMapper;

    public BigDecimal refDailyQty(long projectId, long baseId, long detailId, YearMonth ym) {
        Map<DetailKey, BigDecimal> map = refDailyQtyMap(projectId, baseId, ym);
        return map.getOrDefault(new DetailKey(projectId, baseId, detailId), BigDecimal.ZERO);
    }

    Map<DetailKey, BigDecimal> refDailyQtyMap(Long projectId, Long baseId, YearMonth ym) {
        List<OperatingDailyQtyRow> rows = refMapper.operatingTaskDailyQtys(
                projectId, baseId, ym.atDay(1), ym.atEndOfMonth());
        Map<DetailKey, BigDecimal> out = new LinkedHashMap<>();
        for (OperatingDailyQtyRow row : rows) {
            if (row.pricingDetailId() == null) {
                continue;
            }
            DetailKey key = new DetailKey(row.projectId(), row.baseId(), row.pricingDetailId());
            out.merge(key, OaTexts.nvl(row.qty()), BigDecimal::add);
        }
        return out;
    }

    Map<DetailKey, Integer> taskCountMap(Long projectId, Long baseId) {
        List<OperatingTaskKeyRow> rows = refMapper.operatingTaskRows(projectId, baseId);
        Map<DetailKey, Integer> out = new LinkedHashMap<>();
        for (OperatingTaskKeyRow row : rows) {
            if (row.pricingDetailId() == null) {
                continue;
            }
            DetailKey key = new DetailKey(row.projectId(), row.baseId(), row.pricingDetailId());
            out.merge(key, 1, Integer::sum);
        }
        return out;
    }

    public List<MountedDetailRow> loadScopedMounted(Long projectId, Set<Long> allowedBaseIds) {
        Long baseParam = allowedBaseIds != null && allowedBaseIds.size() == 1
                ? allowedBaseIds.iterator().next() : null;
        return refMapper.mountedDetails(projectId, baseParam).stream()
                .filter(row -> allowedBaseIds == null || allowedBaseIds.contains(row.baseId()))
                .toList();
    }

    public List<InternalSettleMountedDetailView> buildMountedDetailViews(
            long projectId,
            long baseId,
            YearMonth month,
            List<BaseInternalSettlementLineEntity> activeLines,
            Map<DetailKey, BigDecimal> refQtys) {
        List<MountedDetailRow> mounted = refMapper.mountedDetails(projectId, baseId);
        Map<DetailKey, Integer> taskCounts = taskCountMap(projectId, baseId);
        Map<Long, Integer> lineCounts = new LinkedHashMap<>();
        for (BaseInternalSettlementLineEntity line : activeLines) {
            lineCounts.merge(line.getPricingDetailId(), 1, Integer::sum);
        }
        return mounted.stream()
                .map(row -> {
                    DetailKey key = new DetailKey(row.projectId(), row.baseId(), row.detailId());
                    return BaseOperatingInternalSettleMapping.mountedDetailView(
                            row,
                            refQtys.getOrDefault(key, BigDecimal.ZERO),
                            taskCounts.getOrDefault(key, 0),
                            lineCounts.getOrDefault(row.detailId(), 0));
                })
                .toList();
    }

    public List<ProjectOptionView> buildProjectOptions(ProjectRow fixedProject, List<MountedDetailRow> mounted) {
        if (fixedProject != null) {
            return List.of(BaseOperatingInternalSettleMapping.projectOption(fixedProject));
        }
        Map<Long, ProjectOptionView> out = new LinkedHashMap<>();
        for (MountedDetailRow row : mounted) {
            out.putIfAbsent(row.projectId(),
                    new ProjectOptionView(row.projectId(), row.projectCode(), row.projectName()));
        }
        return List.copyOf(out.values());
    }

    public List<BaseOptionView> buildBaseOptions(Set<Long> allowedBaseIds, List<MountedDetailRow> mounted) {
        Set<Long> mountedBaseIds = new LinkedHashSet<>();
        for (MountedDetailRow row : mounted) {
            mountedBaseIds.add(row.baseId());
        }
        return baseRefMapper.allBases().stream()
                .filter(b -> b.operatingEnabled() && b.status() == 1)
                .filter(b -> allowedBaseIds == null || allowedBaseIds.contains(b.id()))
                .filter(b -> mountedBaseIds.isEmpty() || mountedBaseIds.contains(b.id()))
                .map(BaseOperatingInternalSettleMapping::baseOption)
                .toList();
    }
}
