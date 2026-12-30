package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.entity.PrjCustomerPricingEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.mapper.PrjCustomerPricingMapper;
import com.jc.oa.project.mapper.PrjPricingLineMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.support.PricingComboSupport;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.LockSnapshot;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 平铺双侧独立计价写链 (V346/ADR 0011): 客户计价行 upsert + 每个执行环节行一条 (customer_pricing_id, stage)
 * + 执行计价明细独立 upsert; 校验外置 {@link ProjectLineValidator}。
 */
@Transactional
@Service
@RequiredArgsConstructor
public class ProjectFlatPricingWriteService {

    private final PrjCustomerPricingMapper customerPricingMapper;
    private final PrjPricingLineMapper lineMapper;
    private final PrjPricingMapper pricingMapper;
    private final ProjectLineValidator lineValidator;
    private final ProjectFlatPricingValidator validator;
    private final ProjectFlatPricingStageWriter stageWriter;

    /** 兼容入口 (新建项目无旧挂载, 无需确认清价) */
    public void apply(long projectId, ProjectFlatPricingValidator.FlatPlan plan) {
        apply(projectId, plan, false);
    }

    /** 平铺写链入口: plan 已由 {@link ProjectFlatPricingValidator} 校验并解析 */
    public void apply(long projectId, ProjectFlatPricingValidator.FlatPlan plan, boolean confirmUnitPriceReset) {
        List<PrjCustomerPricingEntity> existingRows = customerPricingMapper.selectList(
                Wrappers.<PrjCustomerPricingEntity>lambdaQuery()
                        .eq(PrjCustomerPricingEntity::getProjectId, projectId)
                        .orderByAsc(PrjCustomerPricingEntity::getSortNo)
                        .orderByAsc(PrjCustomerPricingEntity::getId));
        List<PrjPricingLineEntity> lines = lineMapper.selectList(Wrappers.<PrjPricingLineEntity>lambdaQuery()
                .eq(PrjPricingLineEntity::getProjectId, projectId)
                .orderByAsc(PrjPricingLineEntity::getSortNo).orderByAsc(PrjPricingLineEntity::getId));
        List<PrjPricingEntity> details = pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .isNull(PrjPricingEntity::getSupplierId)
                .orderByAsc(PrjPricingEntity::getSortNo).orderByAsc(PrjPricingEntity::getId));
        LockSnapshot snapshot = lineValidator.loadSnapshot(projectId);
        Map<Long, String> stageByLineId = stageByLineId(lines);
        lineValidator.assertUnitResetConfirmed(plan, existingRows, lines, details, snapshot, confirmUnitPriceReset);

        Set<Long> keptRowIds = new HashSet<>();
        for (int i = 0; i < plan.rows.size(); i++) {
            ProjectFlatPricingValidator.RowPlan row = plan.rows.get(i);
            PrjCustomerPricingEntity target = resolveExistingRow(row, existingRows, details);
            if (target == null) {
                target = insertRow(projectId, row, i);
                existingRows.add(target);
            } else {
                lineValidator.assertCustomerRowEditable(target, PricingComboSupport.parseId(row.customerStageId()),
                        row.type(), row.unit(), snapshot);
                updateRow(target, row, i);
            }
            keptRowIds.add(target.getId());
            stageWriter.syncRowStages(projectId, target, row, plan.defaultTemplateId, lines, details, snapshot);
        }
        dropRows(existingRows, keptRowIds, lines, details, stageByLineId, snapshot);
    }

    static PrjCustomerPricingEntity resolveExistingRowOrNull(ProjectFlatPricingValidator.RowPlan row,
            List<PrjCustomerPricingEntity> existingRows, List<PrjPricingEntity> details) {
        Long id = PricingComboSupport.parseId(row.id());
        if (id != null) {
            return rowOfId(id, existingRows);
        }
        Long ownerId = ownerRowIdFromDetails(row, details);
        PrjCustomerPricingEntity owner = ownerId == null ? null : rowOfId(ownerId, existingRows);
        return owner != null ? owner : rowOfKey(row, existingRows);
    }

    private static Map<Long, String> stageByLineId(List<PrjPricingLineEntity> lines) {
        Map<Long, String> out = new LinkedHashMap<>();
        for (PrjPricingLineEntity line : lines) {
            if (line.getId() != null) {
                out.put(line.getId(), OaTexts.text(line.getStage()));
            }
        }
        return out;
    }

    private PrjCustomerPricingEntity resolveExistingRow(ProjectFlatPricingValidator.RowPlan row,
            List<PrjCustomerPricingEntity> existingRows, List<PrjPricingEntity> details) {
        Long id = PricingComboSupport.parseId(row.id());
        if (id != null) {
            return validator.requireExistingRow(id, existingRows);
        }
        return resolveExistingRowOrNull(row, existingRows, details);
    }

    private static PrjCustomerPricingEntity rowOfId(Long id, List<PrjCustomerPricingEntity> rows) {
        for (PrjCustomerPricingEntity row : rows) {
            if (id.equals(row.getId())) {
                return row;
            }
        }
        return null;
    }

    private static PrjCustomerPricingEntity rowOfKey(ProjectFlatPricingValidator.RowPlan row,
            List<PrjCustomerPricingEntity> rows) {
        String key = rowKey(PricingComboSupport.parseId(row.customerStageId()), row.type(),
                row.unit(), row.queue(), row.remark());
        for (PrjCustomerPricingEntity existing : rows) {
            if (rowKey(existing.getCustomerStageId(), existing.getDataType(), existing.getUnit(),
                    existing.getQueue(), existing.getRemark()).equals(key)) {
                return existing;
            }
        }
        return null;
    }

    private static Long ownerRowIdFromDetails(ProjectFlatPricingValidator.RowPlan row,
            List<PrjPricingEntity> details) {
        for (ProjectFlatPricingValidator.StagePlan stage : row.stages()) {
            for (ProjectFlatPricingValidator.DetailPlan d : stage.details()) {
                Long id = PricingComboSupport.parseId(d.id());
                if (id == null) {
                    continue;
                }
                for (PrjPricingEntity existing : details) {
                    if (id.equals(existing.getId()) && existing.getCustomerPricingId() != null) {
                        return existing.getCustomerPricingId();
                    }
                }
            }
        }
        return null;
    }

    private PrjCustomerPricingEntity insertRow(long projectId,
            ProjectFlatPricingValidator.RowPlan row, int sortNo) {
        PrjCustomerPricingEntity entity = new PrjCustomerPricingEntity();
        entity.setProjectId(projectId);
        applyRow(entity, row, sortNo);
        customerPricingMapper.insert(entity);
        return entity;
    }

    private void updateRow(PrjCustomerPricingEntity entity,
            ProjectFlatPricingValidator.RowPlan row, int sortNo) {
        applyRow(entity, row, sortNo);
        customerPricingMapper.updateById(entity);
    }

    private static void applyRow(PrjCustomerPricingEntity entity,
            ProjectFlatPricingValidator.RowPlan row, int sortNo) {
        entity.setCustomerStageId(PricingComboSupport.parseId(row.customerStageId()));
        entity.setDataType(row.type());
        entity.setUnit(row.unit());
        entity.setQueue(row.queue());
        entity.setRemark(row.remark());
        entity.setArPrice(ProjectMapping.num(row.ar()));
        entity.setEstQty(PricingComboSupport.numOrZero(row.est()));
        entity.setSupplierHeadcount(row.people() == null ? 0 : row.people());
        entity.setSortNo(sortNo);
        if (row.disabled() != null) {
            entity.setDisabled(row.disabled());
        } else if (entity.getDisabled() == null) {
            entity.setDisabled(Boolean.FALSE);
        }
    }

    private static String rowKey(Long customerStageId, String type, String unit, String queue,
            String remark) {
        return String.join(ProjectConstants.SEP_BAR, String.valueOf(customerStageId),
                OaTexts.trim(type), OaTexts.trim(unit), OaTexts.trim(queue), OaTexts.trim(remark));
    }

    private void dropRows(List<PrjCustomerPricingEntity> existingRows, Set<Long> keptRowIds,
            List<PrjPricingLineEntity> lines, List<PrjPricingEntity> details,
            Map<Long, String> stageByLineId, LockSnapshot snapshot) {
        List<PrjCustomerPricingEntity> dropped = new ArrayList<>();
        for (PrjCustomerPricingEntity row : existingRows) {
            if (!keptRowIds.contains(row.getId())) {
                dropped.add(row);
            }
        }
        for (PrjCustomerPricingEntity row : dropped) {
            List<PrjPricingEntity> children = new ArrayList<>();
            for (PrjPricingLineEntity line : ProjectFlatPricingStageWriter.linesOf(row.getId(), lines)) {
                children.addAll(ProjectFlatPricingStageWriter.detailsOf(line.getId(), details));
            }
            lineValidator.assertCustomerRowRemovable(row, children, stageByLineId, snapshot);
        }
        for (PrjCustomerPricingEntity row : dropped) {
            for (PrjPricingLineEntity line : ProjectFlatPricingStageWriter.linesOf(row.getId(), lines)) {
                for (PrjPricingEntity child : ProjectFlatPricingStageWriter.detailsOf(line.getId(), details)) {
                    pricingMapper.deleteById(child.getId());
                    details.remove(child);
                }
                lineMapper.deleteById(line.getId());
                lines.remove(line);
            }
            customerPricingMapper.deleteById(row.getId());
            existingRows.remove(row);
        }
    }
}
