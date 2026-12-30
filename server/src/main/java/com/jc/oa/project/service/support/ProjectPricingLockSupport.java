package com.jc.oa.project.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.entity.PrjCustomerPricingEntity;
import com.jc.oa.project.entity.PrjPricingBaseEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.mapper.PrjBaseRefMapper;
import com.jc.oa.project.mapper.PrjSettleRefMapper;
import com.jc.oa.project.mapper.PrjSupplierRefMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 计价配置双侧解耦锁定单源判定 (ADR 0011 / ADR 0015): 读写共用同一套 {@link LockSnapshot} 与判定函数,
 * 消除「前端可改但保存报错」与原因失真; 基地挂载与业务引用保护与供应商口径完全拉齐.
 */
public final class ProjectPricingLockSupport {

    public static final String REASON_CUSTOMER_SETTLE = "已被客户结算引用";
    public static final String REASON_HAS_DONE = "已有完成量";
    public static final String REASON_ACTIVE_OR_SETTLED_APPLY = "存在审批中或已结算的结算申请";
    public static final String REASON_BASE_TASK = "已关联未删除的基地任务";
    public static final String REASON_BASE_INTERNAL_SETTLE = "已被基地内部结算引用";

    private ProjectPricingLockSupport() {
    }

    /** 锁定态结果 (客户计价行) */
    public record RowLock(boolean keyLocked, List<String> keyLockReasons,
            boolean deleteLocked, List<String> deleteLockReasons) {
    }

    /** 锁定态结果 (执行计价明细) */
    public record DetailLock(boolean keyLocked, List<String> keyLockReasons,
            boolean deleteLocked, List<String> deleteLockReasons,
            List<String> pricedSuppliers, List<String> mountedSuppliers,
            List<String> pricedBases, List<String> mountedBases) {

        public DetailLock(boolean keyLocked, List<String> keyLockReasons,
                boolean deleteLocked, List<String> deleteLockReasons,
                List<String> pricedSuppliers, List<String> mountedSuppliers) {
            this(keyLocked, keyLockReasons, deleteLocked, deleteLockReasons,
                    pricedSuppliers, mountedSuppliers, List.of(), List.of());
        }
    }

    /** 锁定态结果 (供应商挂载行解绑) */
    public record UnmountLock(boolean unmountLocked, List<String> unmountLockReasons,
            String statusesText) {
    }

    /** 单项目锁定事实快照 (一次装载, 读装配与写校验共用) */
    public static final class LockSnapshot {
        private final Set<Long> customerSettleCpIds;
        private final Set<Long> activeOrSettledComboIds;
        private final Map<Long, List<String>> mountedSuppliersByCombo;
        private final Map<Long, List<String>> pricedSuppliersByCombo;
        private final Map<Long, List<String>> mountedBasesByDetail;
        private final Map<Long, List<String>> pricedBasesByDetail;
        private final Map<String, List<Integer>> unsettledStatusesBySupCombo;
        private final Set<String> baseTaskKeys;
        private final Set<Long> baseTaskDetailIds;
        private final Set<Long> internalSettleDetailIds;
        private final Set<Long> supplierIdsWithAccount;

        private LockSnapshot(Set<Long> customerSettleCpIds, Set<Long> activeOrSettledComboIds,
                Map<Long, List<String>> mountedSuppliersByCombo,
                Map<Long, List<String>> pricedSuppliersByCombo,
                Map<Long, List<String>> mountedBasesByDetail,
                Map<Long, List<String>> pricedBasesByDetail,
                Map<String, List<Integer>> unsettledStatusesBySupCombo,
                Set<String> baseTaskKeys, Set<Long> baseTaskDetailIds,
                Set<Long> internalSettleDetailIds, Set<Long> supplierIdsWithAccount) {
            this.customerSettleCpIds = customerSettleCpIds;
            this.activeOrSettledComboIds = activeOrSettledComboIds;
            this.mountedSuppliersByCombo = mountedSuppliersByCombo;
            this.pricedSuppliersByCombo = pricedSuppliersByCombo;
            this.mountedBasesByDetail = mountedBasesByDetail;
            this.pricedBasesByDetail = pricedBasesByDetail;
            this.unsettledStatusesBySupCombo = unsettledStatusesBySupCombo;
            this.baseTaskKeys = baseTaskKeys;
            this.baseTaskDetailIds = baseTaskDetailIds;
            this.internalSettleDetailIds = internalSettleDetailIds;
            this.supplierIdsWithAccount = supplierIdsWithAccount;
        }

        public static LockSnapshot empty() {
            return new LockSnapshot(Set.of(), Set.of(), Map.of(), Map.of(), Map.of(), Map.of(),
                    Map.of(), Set.of(), Set.of(), Set.of(), Set.of());
        }

        public static LockSnapshot load(long projectId, List<PrjPricingEntity> mounts,
                PrjSettleRefMapper settleRefMapper, PrjSupplierRefMapper supplierRefMapper) {
            return load(projectId, mounts, List.of(), settleRefMapper, supplierRefMapper, null,
                    Set.of(), Set.of());
        }

        public static LockSnapshot load(long projectId, List<PrjPricingEntity> mounts,
                List<PrjPricingBaseEntity> baseMounts, PrjSettleRefMapper settleRefMapper,
                PrjSupplierRefMapper supplierRefMapper, PrjBaseRefMapper baseRefMapper,
                Set<Long> baseTaskDetailIds, Set<Long> internalSettleDetailIds) {
            Set<Long> cpIds = new HashSet<>(settleRefMapper.customerPricingUsedIds(projectId));
            Set<Long> activeCombos = new HashSet<>(settleRefMapper.activeOrSettledComboIds(projectId));
            Set<String> taskKeys = ProjectPricingLockLoadSupport.loadTaskKeys(projectId, settleRefMapper);
            Set<Long> mergedTaskDetailIds = new HashSet<>(
                    ProjectPricingLockLoadSupport.loadTaskDetailIds(projectId, settleRefMapper));
            if (baseTaskDetailIds != null) {
                mergedTaskDetailIds.addAll(baseTaskDetailIds);
            }
            Set<Long> mergedInternalSettleIds = new HashSet<>(
                    ProjectPricingLockLoadSupport.loadInternalSettleDetailIds(projectId, settleRefMapper));
            if (internalSettleDetailIds != null) {
                mergedInternalSettleIds.addAll(internalSettleDetailIds);
            }
            Map<String, List<Integer>> unsettled =
                    ProjectPricingLockLoadSupport.loadUnsettled(projectId, settleRefMapper);
            ProjectPricingLockLoadSupport.MountIndex sup =
                    ProjectPricingLockLoadSupport.collectSupplierMounts(mounts, supplierRefMapper);
            ProjectPricingLockLoadSupport.MountIndex base =
                    ProjectPricingLockLoadSupport.collectBaseMounts(baseMounts, baseRefMapper);
            Set<Long> supAccounts = new HashSet<>(settleRefMapper.supplierIdsWithAccount());
            return new LockSnapshot(cpIds, activeCombos, sup.mountedMap(), sup.pricedMap(),
                    base.mountedMap(), base.pricedMap(), unsettled, taskKeys,
                    Set.copyOf(mergedTaskDetailIds),
                    Set.copyOf(mergedInternalSettleIds),
                    supAccounts);
        }

        public boolean hasPortalAccount(Long supId) {
            return supId != null && supplierIdsWithAccount.contains(supId);
        }

        public List<String> mountedSuppliers(Long comboId) {
            return comboId == null ? List.of() : mountedSuppliersByCombo.getOrDefault(comboId, List.of());
        }

        public List<String> pricedSuppliers(Long comboId) {
            return comboId == null ? List.of() : pricedSuppliersByCombo.getOrDefault(comboId, List.of());
        }

        public List<String> mountedBases(Long detailId) {
            return detailId == null ? List.of() : mountedBasesByDetail.getOrDefault(detailId, List.of());
        }

        public List<String> pricedBases(Long detailId) {
            return detailId == null ? List.of() : pricedBasesByDetail.getOrDefault(detailId, List.of());
        }

        /** 执行计价明细锁定态: keyLocked = 已生业务 (不含仅挂载); deleteLocked = keyLocked || 已挂载供应商/基地 */
        public DetailLock detailLock(PrjPricingEntity detail, String stage) {
            List<String> keyReasons = new ArrayList<>();
            if (PricingComboSupport.doneOf(detail).signum() > 0) {
                keyReasons.add(REASON_HAS_DONE);
            }
            if (detail.getId() != null && activeOrSettledComboIds.contains(detail.getId())) {
                keyReasons.add(REASON_ACTIVE_OR_SETTLED_APPLY);
            }
            String st = OaTexts.firstNonBlank(stage, OaTexts.text(detail.getStage()));
            boolean hasTask = (detail.getId() != null && baseTaskDetailIds.contains(detail.getId()))
                    || baseTaskKeys.contains(taskKey(st, detail.getDataType(), detail.getUnit()));
            if (hasTask) {
                keyReasons.add(REASON_BASE_TASK);
            }
            if (detail.getId() != null && internalSettleDetailIds.contains(detail.getId())) {
                keyReasons.add(REASON_BASE_INTERNAL_SETTLE);
            }
            List<String> delReasons = new ArrayList<>(keyReasons);
            List<String> mountedSup = mountedSuppliers(detail.getId());
            if (!mountedSup.isEmpty()) {
                delReasons.add("已被供应商「" + String.join("、", mountedSup) + "」挂载");
            }
            List<String> mountedBase = mountedBases(detail.getId());
            if (!mountedBase.isEmpty()) {
                delReasons.add("已被基地「" + String.join("、", mountedBase) + "」挂载");
            }
            return new DetailLock(!keyReasons.isEmpty(), List.copyOf(keyReasons),
                    !delReasons.isEmpty(), List.copyOf(delReasons), pricedSuppliers(detail.getId()),
                    mountedSup, pricedBases(detail.getId()), mountedBase);
        }

        /** 客户计价行锁定态: keyLocked 仅看客户结算引用; deleteLocked = 客户结算引用 || 下属任一执行明细不可删 */
        public RowLock customerRowLock(PrjCustomerPricingEntity cp, List<PrjPricingEntity> childDetails,
                Map<Long, String> stageByLineId) {
            List<String> keyReasons = new ArrayList<>();
            if (cp.getId() != null && customerSettleCpIds.contains(cp.getId())) {
                keyReasons.add(REASON_CUSTOMER_SETTLE);
            }
            Set<String> delReasons = new LinkedHashSet<>(keyReasons);
            for (PrjPricingEntity d : childDetails) {
                String st = stageByLineId.getOrDefault(d.getParentLineId(), OaTexts.text(d.getStage()));
                DetailLock dl = detailLock(d, st);
                for (String r : dl.deleteLockReasons()) {
                    delReasons.add("下属执行计价明细" + r);
                }
            }
            return new RowLock(!keyReasons.isEmpty(), List.copyOf(keyReasons),
                    !delReasons.isEmpty(), List.copyOf(delReasons));
        }

        /** 供应商挂载行解绑锁定态: 存在未完结非草稿结算申请 (1/2/3/4/6; ADR-0022 排除草稿) 即锁 */
        public UnmountLock unmountLock(Long supId, Long comboId) {
            if (supId == null || comboId == null) {
                return new UnmountLock(false, List.of(), "");
            }
            List<Integer> statuses = unsettledStatusesBySupCombo.getOrDefault(supComboKey(supId, comboId), List.of());
            if (statuses.isEmpty()) {
                return new UnmountLock(false, List.of(), "");
            }
            String joined = statuses.stream().distinct().map(ProjectPricingLockSupport::statusText)
                    .reduce((a, b) -> a + "、" + b).orElse("");
            return new UnmountLock(true,
                    List.of("存在未完结结算申请（" + joined + "），暂不可取消挂载"),
                    joined);
        }
    }

    /** 供应商挂载行是否已配置执行参考价或非空价格区间 */
    public static boolean hasPriceConfig(PrjPricingEntity mount) {
        if (mount == null) {
            return false;
        }
        if (mount.getApPrice() != null) {
            return true;
        }
        return !ProjectMapping.rangeRows(mount.getRanges()).isEmpty();
    }

    public static String taskKey(String stage, String dataType, String unit) {
        return String.join(ProjectConstants.SEP_BAR,
                OaTexts.trim(stage), OaTexts.trim(dataType), OaTexts.trim(unit));
    }

    public static String supComboKey(Long supId, Long comboId) {
        return supId + ":" + comboId;
    }

    public static String statusText(Integer status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case 0 -> "草稿";
            case 1 -> "待商务审批";
            case 2 -> "待供应商确认";
            case 3 -> "待总经办审批";
            case 4 -> "待财务审批";
            case 5 -> "已结算";
            case 6 -> "已回退";
            default -> "状态" + status;
        };
    }
}
