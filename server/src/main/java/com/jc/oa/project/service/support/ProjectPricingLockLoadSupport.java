package com.jc.oa.project.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.entity.PrjPricingBaseEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.mapper.PrjBaseRefMapper;
import com.jc.oa.project.mapper.PrjSettleRefMapper;
import com.jc.oa.project.mapper.PrjSupplierRefMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 计价配置锁定快照装载辅件: 一次查询项目供应商/基地挂载与任务/结算引用事实,
 * 供 {@link ProjectPricingLockSupport} 构造 {@code LockSnapshot}。
 */
final class ProjectPricingLockLoadSupport {

    static final class MountIndex {
        private final Map<Long, List<String>> mounted;
        private final Map<Long, List<String>> priced;

        MountIndex(Map<Long, List<String>> mounted, Map<Long, List<String>> priced) {
            this.mounted = mounted;
            this.priced = priced;
        }

        Map<Long, List<String>> mountedMap() {
            return mounted;
        }

        Map<Long, List<String>> pricedMap() {
            return priced;
        }
    }

    private ProjectPricingLockLoadSupport() {
    }

    static Set<String> loadTaskKeys(long projectId, PrjSettleRefMapper settleRefMapper) {
        Set<String> taskKeys = new HashSet<>();
        for (PrjSettleRefMapper.BaseTaskComboRef t : settleRefMapper.baseTaskCombos(projectId)) {
            taskKeys.add(ProjectPricingLockSupport.taskKey(t.stage(), t.dataType(), t.unit()));
        }
        return taskKeys;
    }

    static Set<Long> loadTaskDetailIds(long projectId, PrjSettleRefMapper settleRefMapper) {
        return new HashSet<>(settleRefMapper.baseTaskDetailIds(projectId));
    }

    static Set<Long> loadInternalSettleDetailIds(long projectId, PrjSettleRefMapper settleRefMapper) {
        return new HashSet<>(settleRefMapper.internalSettleDetailIds(projectId));
    }

    static Map<String, List<Integer>> loadUnsettled(long projectId, PrjSettleRefMapper ref) {
        Map<String, List<Integer>> unsettled = new LinkedHashMap<>();
        for (PrjSettleRefMapper.SupApplyRef r : ref.unsettledSupplierApplies(projectId)) {
            String key = ProjectPricingLockSupport.supComboKey(r.supplierId(), r.comboId());
            unsettled.computeIfAbsent(key, x -> new ArrayList<>()).add(r.status());
        }
        return unsettled;
    }

    static MountIndex collectSupplierMounts(List<PrjPricingEntity> mounts, PrjSupplierRefMapper ref) {
        Map<Long, String> cache = new LinkedHashMap<>();
        Map<Long, Set<String>> mounted = new LinkedHashMap<>();
        Map<Long, Set<String>> priced = new LinkedHashMap<>();
        for (PrjPricingEntity m : mounts) {
            if (m.getSupplierId() == null || m.getCombinationRowId() == null) {
                continue;
            }
            String name = cache.computeIfAbsent(m.getSupplierId(),
                    sid -> ProjectPricingSupport.supName(ref, sid));
            mounted.computeIfAbsent(m.getCombinationRowId(), x -> new LinkedHashSet<>()).add(name);
            if (ProjectPricingLockSupport.hasPriceConfig(m)) {
                priced.computeIfAbsent(m.getCombinationRowId(), x -> new LinkedHashSet<>()).add(name);
            }
        }
        return freeze(mounted, priced);
    }

    static MountIndex collectBaseMounts(List<PrjPricingBaseEntity> baseMounts, PrjBaseRefMapper ref) {
        if (baseMounts == null || baseMounts.isEmpty()) {
            return new MountIndex(Map.of(), Map.of());
        }
        Map<Long, String> cache = new LinkedHashMap<>();
        Map<Long, Set<String>> mounted = new LinkedHashMap<>();
        Map<Long, Set<String>> priced = new LinkedHashMap<>();
        for (PrjPricingBaseEntity m : baseMounts) {
            if (m.getBaseId() == null || m.getExecutionDetailId() == null) {
                continue;
            }
            String name = cache.computeIfAbsent(m.getBaseId(), bid -> baseNameOf(ref, bid));
            mounted.computeIfAbsent(m.getExecutionDetailId(), x -> new LinkedHashSet<>()).add(name);
            if (m.getApPrice() != null) {
                priced.computeIfAbsent(m.getExecutionDetailId(), x -> new LinkedHashSet<>()).add(name);
            }
        }
        return freeze(mounted, priced);
    }

    private static String baseNameOf(PrjBaseRefMapper baseRefMapper, Long baseId) {
        String name = baseRefMapper == null ? null : baseRefMapper.baseNameOf(baseId);
        return OaTexts.hasText(name) ? name : "基地#" + baseId;
    }

    private static MountIndex freeze(Map<Long, Set<String>> mounted, Map<Long, Set<String>> priced) {
        Map<Long, List<String>> mountedOut = new LinkedHashMap<>();
        Map<Long, List<String>> pricedOut = new LinkedHashMap<>();
        mounted.forEach((k, v) -> mountedOut.put(k, List.copyOf(v)));
        priced.forEach((k, v) -> pricedOut.put(k, List.copyOf(v)));
        return new MountIndex(mountedOut, pricedOut);
    }
}
