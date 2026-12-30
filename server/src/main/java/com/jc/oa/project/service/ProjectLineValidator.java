package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectPartyRequest;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.PrjComboTemplateEntity;
import com.jc.oa.project.entity.PrjCustomerPricingEntity;
import com.jc.oa.project.entity.PrjPricingBaseEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.mapper.PrjBaseRefMapper;
import com.jc.oa.project.mapper.PrjComboTemplateMapper;
import com.jc.oa.project.mapper.PrjPricingBaseMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjSettleRefMapper;
import com.jc.oa.project.mapper.PrjSupplierRefMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.support.PricingComboSupport;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.DetailLock;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.LockSnapshot;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.RowLock;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.UnmountLock;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 计价配置双侧解耦结构锁校验器 (V297/ADR 0011): 写校验与读装配共用 {@link LockSnapshot}
 * 同一套判定口径, 报错按真实原因区分 (客户结算引用 / 有完成量 / 审批中或已结算申请 / 基地任务 / 已挂载供应商)。
 */
@Component
@RequiredArgsConstructor
public class ProjectLineValidator {

    private final PrjComboTemplateMapper templateMapper;
    private final PrjSettleRefMapper settleRefMapper;
    private final PrjSupplierRefMapper supplierRefMapper;
    private final PrjPricingMapper pricingMapper;
    private final PrjPricingBaseMapper pricingBaseMapper;
    private final PrjBaseRefMapper baseRefMapper;

    /** 装载单项目锁定事实快照 (供写服务与读装配共用) */
    public LockSnapshot loadSnapshot(long projectId) {
        List<PrjPricingEntity> mounts = pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .isNotNull(PrjPricingEntity::getSupplierId)
                .orderByAsc(PrjPricingEntity::getId));
        List<PrjPricingBaseEntity> baseMounts = pricingBaseMapper.selectList(
                Wrappers.<PrjPricingBaseEntity>lambdaQuery()
                        .eq(PrjPricingBaseEntity::getProjectId, projectId)
                        .orderByAsc(PrjPricingBaseEntity::getSortNo)
                        .orderByAsc(PrjPricingBaseEntity::getId));
        return LockSnapshot.load(projectId, mounts, baseMounts, settleRefMapper, supplierRefMapper,
                baseRefMapper, Set.of(), Set.of());
    }

    /** 一级行已下挂组合行 → 换模板拒 (PRJ-0045) */
    public void assertTemplateEditable(List<PrjPricingEntity> existing, PrjPricingLineEntity line,
            Long templateId) {
        if (existing.isEmpty() || Objects.equals(line.getTemplateId(), templateId)) {
            return;
        }
        throw ProjectErrorCode.LINE_LOCKED.of();
    }

    /** 一级行下有组合行 → 删行拒 (PRJ-0045) */
    public void assertLineRemovable(List<PrjPricingEntity> combos) {
        if (combos.isEmpty()) {
            return;
        }
        throw ProjectErrorCode.LINE_LOCKED.of();
    }

    /** 有组合行入参时模板必须选定 → 返回模板行 (PRJ-0047) */
    public PrjComboTemplateEntity requireTemplate(PrjPricingLineEntity line,
            List<ProjectSaveRequest.PricingCombo> inputs) {
        Long templateId = line.getTemplateId();
        PrjComboTemplateEntity template = templateId == null ? null : templateMapper.selectById(templateId);
        if (inputs.isEmpty() || template != null) {
            return template;
        }
        throw ProjectErrorCode.LINE_TEMPLATE_REQUIRED
                .of(line.getSortNo() == null ? 0 : line.getSortNo() + 1);
    }

    /** 同一级下组合因子元组唯一 (PRJ-0043) */
    public void assertNoDup(Set<String> seen, String key) {
        if (seen.add(key)) {
            return;
        }
        throw ProjectErrorCode.COMBO_DUP.of(key);
    }

    /** 旧三层路径: 已生业务组合行禁改因子值 (PRJ-0044) */
    public void assertComboEditable(PrjPricingEntity row, String key) {
        if (!PricingComboSupport.changedKey(row, key) || row.getProjectId() == null) {
            return;
        }
        LockSnapshot snapshot = loadSnapshot(row.getProjectId());
        DetailLock lock = snapshot.detailLock(row, row.getStage());
        if (lock.keyLocked()) {
            throw ProjectErrorCode.COMBO_LOCKED.of(String.join("、", lock.keyLockReasons()));
        }
    }

    /** 执行计价明细已生业务 → 禁改关键字段 (类型/单位); 仅挂载供应商且未生业务允许修改 (PRJ-0044) */
    public void assertDetailKeyEditable(PrjPricingEntity row, String stage, String type, String unit,
            LockSnapshot snapshot) {
        String oldKey = String.join("|", OaTexts.trim(row.getDataType()), OaTexts.trim(row.getUnit()));
        String newKey = String.join("|", OaTexts.trim(type), OaTexts.trim(unit));
        if (oldKey.equals(newKey)) {
            return;
        }
        DetailLock lock = snapshot.detailLock(row, stage);
        if (lock.keyLocked()) {
            throw ProjectErrorCode.COMBO_LOCKED.of(String.join("、", lock.keyLockReasons()));
        }
    }

    /** 客户计价行修改关键字段 (客户环节/数据类型/计价单位): 仅检查客户结算引用, 与执行侧解耦 */
    public void assertCustomerRowEditable(PrjCustomerPricingEntity entity, Long newStageId, String newType,
            String newUnit, LockSnapshot snapshot) {
        if (sameRowKey(entity, newStageId, newType, newUnit)) {
            return;
        }
        RowLock lock = snapshot.customerRowLock(entity, List.of(), Map.of());
        if (lock.keyLocked()) {
            throw ProjectErrorCode.COMBO_LOCKED.of(String.join("、", lock.keyLockReasons()));
        }
    }

    /** 客户计价行删除/整块移除: 同时检查客户结算引用与下属全部执行明细删除锁 */
    public void assertCustomerRowRemovable(PrjCustomerPricingEntity entity,
            List<PrjPricingEntity> childDetails, Map<Long, String> stageByLineId, LockSnapshot snapshot) {
        RowLock lock = snapshot.customerRowLock(entity, childDetails, stageByLineId);
        if (lock.deleteLocked()) {
            throw ProjectErrorCode.COMBO_LOCKED.of(String.join("、", lock.deleteLockReasons()));
        }
    }

    /** 改已挂载执行计价明细「计价单位」未确认 → PRJ-0076 一次列出全部受影响供应商 */
    public void assertUnitResetConfirmed(ProjectFlatPricingValidator.FlatPlan plan,
            List<PrjCustomerPricingEntity> existingRows, List<PrjPricingLineEntity> lines,
            List<PrjPricingEntity> details, LockSnapshot snapshot, boolean confirmed) {
        if (confirmed || details.isEmpty()) {
            return;
        }
        Set<String> affected = new LinkedHashSet<>();
        for (ProjectFlatPricingValidator.RowPlan row : plan.rows) {
            collectRowResetSuppliers(row, existingRows, lines, details, snapshot, affected);
        }
        if (!affected.isEmpty()) {
            throw ProjectErrorCode.UNIT_PRICE_RESET_CONFIRM.of(String.join("、", affected));
        }
    }

    private static void collectRowResetSuppliers(ProjectFlatPricingValidator.RowPlan row,
            List<PrjCustomerPricingEntity> existingRows, List<PrjPricingLineEntity> lines,
            List<PrjPricingEntity> details, LockSnapshot snapshot, Set<String> affected) {
        PrjCustomerPricingEntity target =
                ProjectFlatPricingWriteService.resolveExistingRowOrNull(row, existingRows, details);
        if (target == null) {
            return;
        }
        List<PrjPricingLineEntity> cpLines = ProjectFlatPricingStageWriter.linesOf(target.getId(), lines);
        for (ProjectFlatPricingValidator.StagePlan stage : row.stages()) {
            collectStageResetSuppliers(stage, cpLines, details, snapshot, affected);
        }
    }

    private static void collectStageResetSuppliers(ProjectFlatPricingValidator.StagePlan stage,
            List<PrjPricingLineEntity> cpLines, List<PrjPricingEntity> details,
            LockSnapshot snapshot, Set<String> affected) {
        PrjPricingLineEntity line = ProjectFlatPricingStageWriter.lineOfStage(stage.stage(), cpLines);
        if (line == null) {
            return;
        }
        List<PrjPricingEntity> existing = ProjectFlatPricingStageWriter.detailsOf(line.getId(), details);
        for (ProjectFlatPricingValidator.DetailPlan input : stage.details()) {
            PrjPricingEntity old = ProjectFlatPricingStageWriter.matchDetail(input, existing);
            if (old == null || OaTexts.trim(old.getUnit()).equals(OaTexts.trim(input.unit()))) {
                continue;
            }
            if (!snapshot.detailLock(old, line.getStage()).keyLocked()) {
                affected.addAll(snapshot.mountedSuppliers(old.getId()));
                affected.addAll(snapshot.mountedBases(old.getId()));
            }
        }
    }

    /** 供应商取消挂载保护 (ADR 0011): 存在未完结结算申请 (草稿/审批中/已回退) 的条目禁止取消勾选 */
    public void assertUnmountedUnlocked(long projectId, Long supId, List<PrjPricingEntity> selfRows,
            Map<String, PrjPricingEntity> oldByCombo, List<ProjectPartyRequest.Item> items) {
        if (oldByCombo.isEmpty()) {
            return;
        }
        Set<Long> keptComboIds = new HashSet<>();
        for (ProjectPartyRequest.Item item : items) {
            PrjPricingEntity combo = ProjectPricingSupport.resolveCombo(selfRows, item);
            if (combo.getId() != null) {
                keptComboIds.add(combo.getId());
            }
        }
        LockSnapshot snapshot = loadSnapshot(projectId);
        String supName = ProjectPricingSupport.supName(supplierRefMapper, supId);
        for (PrjPricingEntity old : oldByCombo.values()) {
            checkUnmountItem(supId, supName, old, keptComboIds, snapshot);
        }
    }

    private static void checkUnmountItem(Long supId, String supName, PrjPricingEntity old,
            Set<Long> keptComboIds, LockSnapshot snapshot) {
        Long comboId = old.getCombinationRowId();
        if (comboId == null || keptComboIds.contains(comboId)) {
            return;
        }
        UnmountLock lock = snapshot.unmountLock(supId, comboId);
        if (lock.unmountLocked()) {
            String label = ProjectMapping.combo(old.getDataType(), old.getUnit(), old.getStage());
            throw ProjectErrorCode.SUP_UNMOUNT_LOCKED.of(supName, label, lock.statusesText());
        }
    }

    private static boolean sameRowKey(PrjCustomerPricingEntity entity, Long newStageId, String newType,
            String newUnit) {
        String oldKey = entity.getCustomerStageId() + "|" + OaTexts.trim(entity.getDataType())
                + "|" + OaTexts.trim(entity.getUnit());
        String newKey = newStageId + "|" + OaTexts.trim(newType) + "|" + OaTexts.trim(newUnit);
        return oldKey.equals(newKey);
    }

    /** 旧三层路径: 禁删组合行 (未生业务且未挂载) */
    public void assertComboRemovable(PrjPricingEntity row) {
        if (row.getProjectId() == null) {
            return;
        }
        assertComboRemovable(row, row.getStage(), loadSnapshot(row.getProjectId()));
    }

    /** 执行计价明细禁删 (已生业务 或 已被供应商挂载; PRJ-0044 带具体原因) */
    public void assertComboRemovable(PrjPricingEntity row, String stage, LockSnapshot snapshot) {
        DetailLock lock = snapshot.detailLock(row, stage);
        if (lock.deleteLocked()) {
            throw ProjectErrorCode.COMBO_LOCKED.of(String.join("、", lock.deleteLockReasons()));
        }
    }
}
