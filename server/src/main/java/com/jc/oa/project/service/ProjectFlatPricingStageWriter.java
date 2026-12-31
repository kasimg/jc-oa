package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.entity.PrjCustomerPricingEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.mapper.PrjPricingLineMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.support.PricingComboSupport;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.LockSnapshot;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 平铺双侧计价写链: 客户计价行下执行环节行与执行计价明细同步, 含挂载行同步与改单位清价留痕 (V346/ADR 0011) */
@Component
@Transactional
@RequiredArgsConstructor
public class ProjectFlatPricingStageWriter {

    private final PrjPricingLineMapper lineMapper;
    private final PrjPricingMapper pricingMapper;
    private final ProjectLineValidator lineValidator;
    private final ProjectFlatPricingMountWriter mountWriter;

    void syncRowStages(long projectId, PrjCustomerPricingEntity cp,
            ProjectFlatPricingValidator.RowPlan row, Long templateId,
            List<PrjPricingLineEntity> lines, List<PrjPricingEntity> details,
            LockSnapshot snapshot) {
        List<PrjPricingLineEntity> cpLines = linesOf(cp.getId(), lines);
        Set<String> wanted = new HashSet<>();
        for (int i = 0; i < row.stages().size(); i++) {
            ProjectFlatPricingValidator.StagePlan stage = row.stages().get(i);
            wanted.add(stage.stage());
            PrjPricingLineEntity line = lineOfStage(stage.stage(), cpLines);
            if (line == null) {
                line = new PrjPricingLineEntity();
                line.setProjectId(projectId);
                line.setCustomerPricingId(cp.getId());
                line.setStage(stage.stage());
                line.setTemplateId(templateId);
                line.setSortNo(i);
                lineMapper.insert(line);
                lines.add(line);
                cpLines.add(line);
            } else {
                line.setTemplateId(templateId);
                line.setSortNo(i);
                lineMapper.updateById(line);
            }
            syncDetails(cp, line, stage.details(), details, snapshot);
        }
        for (PrjPricingLineEntity old : cpLines) {
            if (wanted.contains(old.getStage())) {
                continue;
            }
            List<PrjPricingEntity> children = detailsOf(old.getId(), details);
            for (PrjPricingEntity child : children) {
                lineValidator.assertComboRemovable(child, old.getStage(), snapshot);
            }
            for (PrjPricingEntity child : children) {
                pricingMapper.deleteById(child.getId());
                details.remove(child);
            }
            lineMapper.deleteById(old.getId());
            lines.remove(old);
        }
    }

    static List<PrjPricingLineEntity> linesOf(Long cpId, List<PrjPricingLineEntity> lines) {
        List<PrjPricingLineEntity> out = new ArrayList<>();
        for (PrjPricingLineEntity line : lines) {
            if (cpId != null && cpId.equals(line.getCustomerPricingId())) {
                out.add(line);
            }
        }
        return out;
    }

    static PrjPricingLineEntity lineOfStage(String stage, List<PrjPricingLineEntity> lines) {
        for (PrjPricingLineEntity line : lines) {
            if (stage.equals(line.getStage())) {
                return line;
            }
        }
        return null;
    }

    static List<PrjPricingEntity> detailsOf(Long lineId, List<PrjPricingEntity> details) {
        List<PrjPricingEntity> out = new ArrayList<>();
        for (PrjPricingEntity row : details) {
            if (lineId != null && lineId.equals(row.getParentLineId())) {
                out.add(row);
            }
        }
        return out;
    }

    private void syncDetails(PrjCustomerPricingEntity cp, PrjPricingLineEntity line,
            List<ProjectFlatPricingValidator.DetailPlan> inputs, List<PrjPricingEntity> details,
            LockSnapshot snapshot) {
        List<PrjPricingEntity> existing = detailsOf(line.getId(), details);
        Set<Long> kept = new HashSet<>();
        for (int i = 0; i < inputs.size(); i++) {
            ProjectFlatPricingValidator.DetailPlan input = inputs.get(i);
            PrjPricingEntity row = matchDetail(input, existing);
            if (OaTexts.hasText(input.id()) && row == null) {
                throw ProjectErrorCode.PRICING_NOT_FOUND.of();
            }
            if (row == null) {
                row = insertDetail(cp, line, input, i);
                details.add(row);
            } else {
                updateDetail(row, cp, line, input, i, snapshot);
            }
            kept.add(row.getId());
        }
        for (PrjPricingEntity old : existing) {
            if (kept.contains(old.getId())) {
                continue;
            }
            lineValidator.assertComboRemovable(old, line.getStage(), snapshot);
            pricingMapper.deleteById(old.getId());
            details.remove(old);
        }
    }

    static PrjPricingEntity matchDetail(ProjectFlatPricingValidator.DetailPlan input,
            List<PrjPricingEntity> existing) {
        Long id = PricingComboSupport.parseId(input.id());
        if (id != null) {
            return findById(existing, id);
        }
        String key = detailKey(input);
        for (PrjPricingEntity row : existing) {
            if (detailKey(row).equals(key)) {
                return row;
            }
        }
        return matchByDimensions(input, existing);
    }

    private static PrjPricingEntity findById(List<PrjPricingEntity> existing, Long id) {
        for (PrjPricingEntity row : existing) {
            if (id.equals(row.getId())) {
                return row;
            }
        }
        return null;
    }

    /** 省略明细主键改单位: 类型/队列/备注一致且唯一时视为同一明细, 仍走改单位确认与清价保护 */
    private static PrjPricingEntity matchByDimensions(ProjectFlatPricingValidator.DetailPlan input,
            List<PrjPricingEntity> existing) {
        PrjPricingEntity hit = null;
        for (PrjPricingEntity row : existing) {
            if (OaTexts.trim(row.getDataType()).equals(OaTexts.trim(input.type()))
                    && OaTexts.trim(row.getQueue()).equals(OaTexts.trim(input.queue()))
                    && OaTexts.trim(row.getRemark()).equals(OaTexts.trim(input.remark()))) {
                if (hit != null) {
                    return null;
                }
                hit = row;
            }
        }
        return hit;
    }

    private static String detailKey(ProjectFlatPricingValidator.DetailPlan input) {
        return String.join(ProjectConstants.SEP_BAR, input.type(), input.unit(), OaTexts.trim(input.queue()), OaTexts.trim(input.remark()));
    }
    private static String detailKey(PrjPricingEntity row) {
        return String.join(ProjectConstants.SEP_BAR, OaTexts.trim(row.getDataType()),
                OaTexts.trim(row.getUnit()), OaTexts.trim(row.getQueue()), OaTexts.trim(row.getRemark()));
    }
    private PrjPricingEntity insertDetail(PrjCustomerPricingEntity cp, PrjPricingLineEntity line,
            ProjectFlatPricingValidator.DetailPlan input, int sortNo) {
        PrjPricingEntity row = new PrjPricingEntity();
        row.setProjectId(cp.getProjectId());
        row.setCustomerPricingId(cp.getId());
        row.setParentLineId(line.getId());
        row.setStage(line.getStage());
        row.setRanges(ProjectMapping.toJson(List.of()));
        row.setBaseDone(PricingComboSupport.numOrZero(input.baseDone()));
        row.setEstQty(BigDecimal.ZERO);
        row.setSupplierHeadcount(0);
        applyDetail(row, input, sortNo);
        pricingMapper.insert(row);
        return row;
    }

    private void updateDetail(PrjPricingEntity row, PrjCustomerPricingEntity cp,
            PrjPricingLineEntity line, ProjectFlatPricingValidator.DetailPlan input, int sortNo,
            LockSnapshot snapshot) {
        String oldType = OaTexts.trim(row.getDataType());
        String oldUnit = OaTexts.trim(row.getUnit());
        String newType = OaTexts.trim(input.type());
        String newUnit = OaTexts.trim(input.unit());
        boolean typeChanged = !oldType.equals(newType);
        boolean unitChanged = !oldUnit.equals(newUnit);

        lineValidator.assertDetailKeyEditable(row, line.getStage(), input.type(), input.unit(), snapshot);
        boolean changed = typeChanged || unitChanged;
        ProjectFlatPricingMountWriter.Capture capture = changed
                ? mountWriter.capture(row, unitChanged) : null;
        row.setCustomerPricingId(cp.getId());
        row.setParentLineId(line.getId());
        row.setStage(line.getStage());
        if (input.baseDone() != null) {
            row.setBaseDone(PricingComboSupport.numOrZero(input.baseDone()));
        }
        applyDetail(row, input, sortNo);
        updateRow(row);
        if (changed) {
            mountWriter.apply(row, line.getStage(), oldType, oldUnit, newType, newUnit, unitChanged, capture);
        }
    }

    private void updateRow(PrjPricingEntity row) {
        LambdaUpdateWrapper<PrjPricingEntity> wrapper = Wrappers.<PrjPricingEntity>lambdaUpdate()
                .eq(PrjPricingEntity::getId, row.getId())
                .set(PrjPricingEntity::getCustomerPricingId, row.getCustomerPricingId())
                .set(PrjPricingEntity::getParentLineId, row.getParentLineId())
                .set(PrjPricingEntity::getStage, row.getStage())
                .set(PrjPricingEntity::getDataType, row.getDataType())
                .set(PrjPricingEntity::getUnit, row.getUnit())
                .set(PrjPricingEntity::getQueue, row.getQueue())
                .set(PrjPricingEntity::getRemark, row.getRemark())
                .set(PrjPricingEntity::getFactorVals, row.getFactorVals())
                .set(PrjPricingEntity::getApPrice, row.getApPrice())
                .set(PrjPricingEntity::getBaseDone, row.getBaseDone())
                .set(PrjPricingEntity::getDoneManual, row.getDoneManual())
                .set(PrjPricingEntity::getDoneQty, row.getDoneQty())
                .set(PrjPricingEntity::getSortNo, row.getSortNo())
                .set(PrjPricingEntity::getEstQty, row.getEstQty())
                .set(PrjPricingEntity::getArPrice, row.getArPrice())
                .set(PrjPricingEntity::getSupplierHeadcount, row.getSupplierHeadcount())
                .set(PrjPricingEntity::getDisabled, row.getDisabled());
        pricingMapper.update(null, wrapper);
    }

    private static void applyDetail(PrjPricingEntity row,
            ProjectFlatPricingValidator.DetailPlan input, int sortNo) {
        row.setDataType(input.type());
        row.setUnit(input.unit());
        row.setQueue(input.queue());
        row.setRemark(input.remark());
        row.setFactorVals(valsJson(input.type(), input.unit()));
        row.setApPrice(ProjectMapping.num(input.ap()));
        row.setDoneManual(PricingComboSupport.numOrZero(input.doneManual()));
        row.setDoneQty(PricingComboSupport.doneOf(row));
        row.setSortNo(sortNo);
        if (input.disabled() != null) {
            row.setDisabled(input.disabled());
        } else if (row.getDisabled() == null) {
            row.setDisabled(Boolean.FALSE);
        }
    }

    static String valsJson(String type, String unit) {
        Map<String, String> vals = new LinkedHashMap<>();
        vals.put(ProjectConstants.FACTOR_CODE_DATA_TYPE, OaTexts.trim(type));
        vals.put(ProjectConstants.FACTOR_CODE_UNIT, OaTexts.trim(unit));
        return ProjectMapping.toJson(vals);
    }
}
