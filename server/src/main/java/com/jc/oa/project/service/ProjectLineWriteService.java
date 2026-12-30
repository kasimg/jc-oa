package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.PrjComboTemplateEntity;
import com.jc.oa.project.entity.PrjFactorEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.mapper.PrjComboTemplateMapper;
import com.jc.oa.project.mapper.PrjDictRefMapper;
import com.jc.oa.project.mapper.PrjFactorMapper;
import com.jc.oa.project.mapper.PrjPricingLineMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapping.PricingConfigMapping;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import com.jc.oa.project.service.support.PricingComboSupport;
import com.jc.oa.project.service.support.ProjectLegacyPricingSupport;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 三层计价结构写服务 (V297): 客户环节 stages → 执行环节一级明细自动带出; 二级组合行
 * upsert (因子值元组唯一 / 模板因子集 / 值域字典) + 结构锁 (有量或已结算 → 禁删/禁改因子值;
 * 一级有组合行 → 模板锁定)。规则块外置 {@link ProjectLineValidator}。
 */
@Transactional
@Service
@RequiredArgsConstructor
public class ProjectLineWriteService {

    private final PrjPricingLineMapper lineMapper;
    private final PrjPricingMapper pricingMapper;
    private final PrjComboTemplateMapper templateMapper;
    private final PrjFactorMapper factorMapper;
    private final PrjDictRefMapper dictRefMapper;
    private final ProjectLineValidator validator;

    /** 新三层入口: stageOrder = 客户环节执行环节集 (空 = 以入参 lines 的 stage 为准) */
    public void apply(long projectId, List<String> stageOrder, List<ProjectSaveRequest.PricingLine> inputs) {
        List<PrjPricingLineEntity> lines = lineMapper.selectList(Wrappers.<PrjPricingLineEntity>lambdaQuery()
                .eq(PrjPricingLineEntity::getProjectId, projectId)
                .orderByAsc(PrjPricingLineEntity::getSortNo).orderByAsc(PrjPricingLineEntity::getId));
        List<PrjPricingEntity> combos = comboRows(projectId);
        List<String> stages = desiredStages(stageOrder, inputs);
        dropLines(lines, stages, combos);
        for (int i = 0; i < stages.size(); i++) {
            upsertLine(projectId, stages.get(i), i, inputOf(inputs, stages.get(i)), lines, combos);
        }
    }

    /** legacy 平铺 pricing[] 入口: 按 stage 分组 → 类型×单位 默认模板组合行 */
    public void applyLegacy(long projectId, List<String> stageOrder, List<ProjectSaveRequest.Line> rows) {
        if (rows == null) {
            return;
        }
        String templateId = ProjectLegacyPricingSupport.legacyTemplateId(templateMapper);
        apply(projectId, stageOrder, ProjectLegacyPricingSupport.toLines(rows, templateId));
    }

    private List<PrjPricingEntity> comboRows(long projectId) {
        return pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .isNull(PrjPricingEntity::getSupplierId)
                .orderByAsc(PrjPricingEntity::getSortNo).orderByAsc(PrjPricingEntity::getId));
    }

    private static List<String> desiredStages(List<String> stageOrder,
            List<ProjectSaveRequest.PricingLine> inputs) {
        if (stageOrder != null && !stageOrder.isEmpty()) {
            return stageOrder;
        }
        List<String> out = new ArrayList<>();
        if (inputs != null) {
            for (ProjectSaveRequest.PricingLine line : inputs) {
                String stage = OaTexts.trim(line.stage());
                if (!stage.isEmpty() && !out.contains(stage)) {
                    out.add(stage);
                }
            }
        }
        return out;
    }

    private void dropLines(List<PrjPricingLineEntity> lines, List<String> stages,
            List<PrjPricingEntity> combos) {
        Iterator<PrjPricingLineEntity> it = lines.iterator();
        while (it.hasNext()) {
            PrjPricingLineEntity line = it.next();
            if (stages.contains(line.getStage())) {
                continue;
            }
            validator.assertLineRemovable(combosOf(line.getId(), combos));
            lineMapper.deleteById(line.getId());
            it.remove();
        }
    }

    private static ProjectSaveRequest.PricingLine inputOf(List<ProjectSaveRequest.PricingLine> inputs,
            String stage) {
        if (inputs == null) {
            return null;
        }
        for (ProjectSaveRequest.PricingLine line : inputs) {
            if (stage.equals(OaTexts.trim(line.stage()))) {
                return line;
            }
        }
        return null;
    }

    private void upsertLine(long projectId, String stage, int sortNo,
            ProjectSaveRequest.PricingLine input, List<PrjPricingLineEntity> lines,
            List<PrjPricingEntity> combos) {
        PrjPricingLineEntity line = null;
        for (PrjPricingLineEntity l : lines) {
            if (stage.equals(l.getStage())) {
                line = l;
            }
        }
        List<PrjPricingEntity> existing = line == null ? List.of() : combosOf(line.getId(), combos);
        Long templateId = input == null ? null : PricingComboSupport.parseId(input.templateId());
        if (line == null) {
            line = new PrjPricingLineEntity();
            line.setProjectId(projectId);
            line.setStage(stage);
            line.setTemplateId(templateId);
            line.setSortNo(sortNo);
            lineMapper.insert(line);
            lines.add(line);
        } else {
            if (input != null) {
                validator.assertTemplateEditable(existing, line, templateId);
                line.setTemplateId(templateId);
            }
            line.setSortNo(sortNo);
            lineMapper.updateById(line);
        }
        List<ProjectSaveRequest.PricingCombo> comboInputs = input == null || input.combos() == null
                ? List.of() : input.combos();
        syncCombos(line, comboInputs, existing);
    }

    private static List<PrjPricingEntity> combosOf(Long lineId, List<PrjPricingEntity> combos) {
        List<PrjPricingEntity> out = new ArrayList<>();
        for (PrjPricingEntity c : combos) {
            if (lineId != null && lineId.equals(c.getParentLineId())) {
                out.add(c);
            }
        }
        return out;
    }

    private void syncCombos(PrjPricingLineEntity line, List<ProjectSaveRequest.PricingCombo> inputs,
            List<PrjPricingEntity> existing) {
        PrjComboTemplateEntity template = validator.requireTemplate(line, inputs);
        List<String> factorCodes = template == null ? List.of()
                : PricingConfigMapping.stringList(template.getFactorCodes());
        Map<String, PricingComboSupport.FactorMeta> factors = factorMeta();
        Set<String> seen = new HashSet<>();
        Set<Long> kept = new HashSet<>();
        for (int i = 0; i < inputs.size(); i++) {
            ProjectSaveRequest.PricingCombo in = inputs.get(i);
            Map<String, String> vals = PricingConfigMapping.normalizeVals(in.vals());
            String factorKey = PricingComboSupport.comboKey(vals);
            String key = PricingComboSupport.itemKey(vals, in.queue(), in.remark());
            validator.assertNoDup(seen, key);
            if (template != null) {
                PricingComboSupport.assertValsInTemplate(vals, factorCodes, template.getName());
            }
            PricingComboSupport.assertValsInDict(dictRefMapper, vals, factors);
            kept.add(upsertCombo(line, in, vals, factorKey, key, existing, i));
        }
        deleteCombos(existing, kept);
    }

    private Long upsertCombo(PrjPricingLineEntity line, ProjectSaveRequest.PricingCombo in,
            Map<String, String> vals, String factorKey, String key,
            List<PrjPricingEntity> existing, int sortNo) {
        PrjPricingEntity row = PricingComboSupport.matchExisting(in, existing, key);
        if (row == null) {
            row = new PrjPricingEntity();
            row.setProjectId(line.getProjectId());
            row.setParentLineId(line.getId());
            row.setStage(line.getStage());
            row.setRanges(ProjectMapping.toJson(List.of()));
            row.setSupplierHeadcount(in.people() == null ? 0 : in.people());
            row.setSortNo(sortNo);
            row.setBaseDone(PricingComboSupport.numOrZero(in.baseDone()));
            row.setDoneManual(PricingComboSupport.numOrZero(in.doneManual()));
            row.setEstQty(PricingComboSupport.numOrZero(in.est()));
            row.setApPrice(ProjectMapping.num(in.ap()));
            row.setArPrice(ProjectMapping.num(in.ar()));
            row.setRemark(OaTexts.blankToNull(in.remark()));
            row.setQueue(OaTexts.blankToNull(in.queue()));
            PricingComboSupport.applyVals(row, vals);
            row.setDoneQty(PricingComboSupport.doneOf(row));
            pricingMapper.insert(row);
            return row.getId();
        }
        validator.assertComboEditable(row, factorKey);
        PricingComboSupport.applyVals(row, vals);
        row.setStage(line.getStage());
        row.setSortNo(sortNo);
        PricingComboSupport.applyEdits(row, in);
        row.setDoneQty(PricingComboSupport.doneOf(row));
        pricingMapper.updateById(row);
        LambdaUpdateWrapper<PrjPricingEntity> nulls = ProjectPricingSupport.nullUpdates(row, in);
        if (nulls != null) {
            pricingMapper.update(null, nulls);
        }
        return row.getId();
    }

    private void deleteCombos(List<PrjPricingEntity> existing, Set<Long> kept) {
        for (PrjPricingEntity row : existing) {
            if (kept.contains(row.getId())) {
                continue;
            }
            validator.assertComboRemovable(row);
            pricingMapper.deleteById(row.getId());
        }
    }

    private Map<String, PricingComboSupport.FactorMeta> factorMeta() {
        Map<String, PricingComboSupport.FactorMeta> out = new LinkedHashMap<>();
        for (PrjFactorEntity f : factorMapper.selectList(Wrappers.<PrjFactorEntity>lambdaQuery())) {
            out.put(OaTexts.text(f.getCode()), new PricingComboSupport.FactorMeta(
                    OaTexts.text(f.getCode()), OaTexts.text(f.getLabel()), OaTexts.text(f.getDictType())));
        }
        return out;
    }
}
