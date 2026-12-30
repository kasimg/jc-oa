package com.jc.oa.project.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.dto.ComboTemplateSaveRequest;
import com.jc.oa.project.dto.CustomerStageSaveRequest;
import com.jc.oa.project.dto.FactorSaveRequest;
import com.jc.oa.project.dto.PricingConfigDelRequest;
import com.jc.oa.project.dto.PricingConfigView;
import com.jc.oa.project.entity.PrjComboTemplateEntity;
import com.jc.oa.project.entity.PrjCustomerStageEntity;
import com.jc.oa.project.entity.PrjFactorEntity;
import com.jc.oa.project.mapper.PrjComboTemplateMapper;
import com.jc.oa.project.mapper.PrjCustomerStageMapper;
import com.jc.oa.project.mapper.PrjFactorMapper;
import com.jc.oa.project.mapping.PricingConfigMapping;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.support.PricingConfigSupport;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 环节计价配置面写服务 (客户环节字典 / 因子池 / 组合模板库): 结构锁与唯一闸外置
 * {@link ProjectPricingConfigValidator}; 每次写回全量快照 (前端重注配置面)。
 */
@Transactional
@Service
@RequiredArgsConstructor
public class ProjectPricingConfigWriteService {

    private final PrjCustomerStageMapper stageMapper;
    private final PrjFactorMapper factorMapper;
    private final PrjComboTemplateMapper templateMapper;
    private final ProjectPricingConfigValidator validator;
    private final ProjectPricingConfigQueryService queryService;

    /** 客户环节保存 (id 空 = 新建): 名称唯一, stages ⊆ acceptStage 值域且非空; 被引用后 stages 锁改 */
    public PricingConfigView saveCustomerStage(CustomerStageSaveRequest req) {
        String name = OaTexts.trim(req.name());
        List<String> stages = PricingConfigSupport.stageList(req.stages());
        validator.assertStagesValid(stages);
        PrjCustomerStageEntity existing = validator.stageOrNull(req.id());
        Long selfId = existing == null ? null : existing.getId();
        validator.assertStageNameFree(name, selfId);
        if (existing != null && !stages.equals(PricingConfigMapping.stringList(existing.getStages()))) {
            validator.assertStageNotReferenced(selfId);
        }
        PrjCustomerStageEntity row = existing == null ? new PrjCustomerStageEntity() : existing;
        row.setName(name);
        row.setStages(ProjectMapping.toJson(stages));
        row.setSortNo(req.sortNo() == null ? (existing == null ? 0 : existing.getSortNo()) : req.sortNo());
        if (existing == null) {
            stageMapper.insert(row);
        } else {
            stageMapper.updateById(row);
        }
        return queryService.snapshot();
    }

    /** 客户环节删除 (被项目引用 → 锁拒) */
    public PricingConfigView deleteCustomerStage(PricingConfigDelRequest req) {
        PrjCustomerStageEntity row = validator.stageOrNull(req.id());
        validator.assertStageNotReferenced(row.getId());
        stageMapper.deleteById(row.getId());
        return queryService.snapshot();
    }

    /** 因子保存: code 稳定标识不可改, dictType 须有值集; active 缺省 true */
    public PricingConfigView saveFactor(FactorSaveRequest req) {
        String code = OaTexts.trim(req.code());
        PrjFactorEntity existing = validator.factorOrNull(req.id());
        validator.assertFactorEditable(existing);
        validator.assertFactorCodeLocked(existing, code);
        validator.assertFactorCodeFree(code, existing == null ? null : existing.getId());
        String dictType = OaTexts.trim(req.dictType());
        validator.assertFactorDict(dictType);
        PrjFactorEntity row = existing == null ? new PrjFactorEntity() : existing;
        row.setCode(code);
        row.setLabel(OaTexts.trim(req.label()));
        row.setDictType(dictType);
        row.setSemantic(OaTexts.blankToNull(req.semantic()));
        row.setSortNo(req.sortNo() == null ? (existing == null ? 0 : existing.getSortNo()) : req.sortNo());
        row.setActive(req.active() == null
                ? (existing == null ? Boolean.TRUE : existing.getActive()) : req.active());
        if (existing == null) {
            factorMapper.insert(row);
        } else {
            factorMapper.updateById(row);
        }
        return queryService.snapshot();
    }

    /** 因子删除 (被模板引用 → 锁拒) */
    public PricingConfigView deleteFactor(PricingConfigDelRequest req) {
        PrjFactorEntity row = validator.factorOrNull(req.id());
        validator.assertFactorDeletable(row);
        validator.assertFactorNotReferenced(row.getCode());
        factorMapper.deleteById(row.getId());
        return queryService.snapshot();
    }

    /** 组合模板保存: 名唯一, 因子集非空且在因子池; 被项目一级明细引用后因子集锁改 */
    public PricingConfigView saveComboTemplate(ComboTemplateSaveRequest req) {
        String name = OaTexts.trim(req.name());
        List<String> codes = PricingConfigSupport.stageList(req.factorCodes());
        PrjComboTemplateEntity existing = validator.templateOrNull(req.id());
        Long selfId = existing == null ? null : existing.getId();
        validator.assertTemplateEditable(existing, name);
        validator.assertTemplateNameFree(name, selfId);
        validator.assertFactorsExist(codes);
        if (existing != null && !codes.equals(PricingConfigMapping.stringList(existing.getFactorCodes()))) {
            validator.assertTemplateNotReferenced(selfId);
        }
        PrjComboTemplateEntity row = existing == null ? new PrjComboTemplateEntity() : existing;
        row.setName(name);
        row.setFactorCodes(ProjectMapping.toJson(codes));
        row.setSortNo(req.sortNo() == null ? (existing == null ? 0 : existing.getSortNo()) : req.sortNo());
        if (existing == null) {
            templateMapper.insert(row);
        } else {
            templateMapper.updateById(row);
        }
        return queryService.snapshot();
    }

    /** 组合模板删除 (被项目一级明细引用 → 锁拒) */
    public PricingConfigView deleteComboTemplate(PricingConfigDelRequest req) {
        PrjComboTemplateEntity row = validator.templateOrNull(req.id());
        validator.assertTemplateDeletable(row);
        validator.assertTemplateNotReferenced(row.getId());
        templateMapper.deleteById(row.getId());
        return queryService.snapshot();
    }
}
