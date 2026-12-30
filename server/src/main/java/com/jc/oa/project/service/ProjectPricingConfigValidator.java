package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.entity.PrjComboTemplateEntity;
import com.jc.oa.project.entity.PrjCustomerStageEntity;
import com.jc.oa.project.entity.PrjFactorEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.mapper.PrjComboTemplateMapper;
import com.jc.oa.project.mapper.PrjCustomerStageMapper;
import com.jc.oa.project.mapper.PrjDictRefMapper;
import com.jc.oa.project.mapper.PrjFactorMapper;
import com.jc.oa.project.mapper.PrjPricingLineMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import com.jc.oa.project.mapping.PricingConfigMapping;
import com.jc.oa.project.service.support.PricingConfigSupport;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 环节计价配置面校验器 (V297): 字典值域 / 结构锁 (客户环节被项目引用 → 禁删禁改
 * 执行环节集; 因子被模板引用 → 禁删; 模板被项目一级明细引用 → 禁删禁改因子集)。
 */
@Component
@RequiredArgsConstructor
public class ProjectPricingConfigValidator {

    private final PrjDictRefMapper dictRefMapper;
    private final PrjCustomerStageMapper stageMapper;
    private final PrjProjectMapper projectMapper;
    private final PrjFactorMapper factorMapper;
    private final PrjComboTemplateMapper templateMapper;
    private final PrjPricingLineMapper lineMapper;

    /** 客户环节行: id 空 → null (新建); 非法/不存在 → PRJ-0061 */
    public PrjCustomerStageEntity stageOrNull(String id) {
        if (!OaTexts.hasText(id)) {
            return null;
        }
        PrjCustomerStageEntity row = null;
        try {
            row = stageMapper.selectById(Long.valueOf(OaTexts.trim(id)));
        } catch (NumberFormatException e) {
            throw ProjectErrorCode.CUSTOMER_STAGE_BAD.of(id);
        }
        if (row == null) {
            throw ProjectErrorCode.CUSTOMER_STAGE_BAD.of(id);
        }
        return row;
    }

    /** 客户环节执行环节集: 非空且 ⊆ acceptStage 字典值域 (字典空放行, 同 PRJ-0030 口径) */
    public void assertStagesValid(List<String> stages) {
        if (stages.isEmpty()) {
            throw ProjectErrorCode.CUSTOMER_STAGE_STAGES_BAD.of(OaConstants.EMPTY);
        }
        Set<String> allowed = PricingConfigSupport.dictValues(dictRefMapper,
                ProjectConstants.DICT_TYPE_ACCEPT_STAGE);
        for (String stage : stages) {
            if (allowed.contains(stage)) {
                continue;
            }
            if (allowed.isEmpty()) {
                return;
            }
            throw ProjectErrorCode.CUSTOMER_STAGE_STAGES_BAD.of(stage);
        }
    }

    /** 客户环节名称在册唯一 (排除自身) */
    public void assertStageNameFree(String name, Long selfId) {
        long n = stageMapper.selectCount(Wrappers.<PrjCustomerStageEntity>lambdaQuery()
                .eq(PrjCustomerStageEntity::getName, name)
                .ne(selfId != null, PrjCustomerStageEntity::getId, selfId));
        if (n > 0) {
            throw ProjectErrorCode.CUSTOMER_STAGE_NAME_DUP.of(name);
        }
    }

    /** 客户环节被项目引用 → 禁删 / 禁改执行环节集合 (V306 查 customer_stage_ids 数组包含) */
    public void assertStageNotReferenced(Long stageId) {
        if (projectMapper.countByCustomerStageId(stageId) > 0) {
            throw ProjectErrorCode.CUSTOMER_STAGE_IN_USE.of(String.valueOf(stageId));
        }
    }

    /** 因子行: id 空 → null; 不存在 → PRJ-0058 */
    public PrjFactorEntity factorOrNull(String id) {
        if (!OaTexts.hasText(id)) {
            return null;
        }
        PrjFactorEntity row = factorMapper.selectById(Long.valueOf(OaTexts.trim(id)));
        if (row == null) {
            throw ProjectErrorCode.FACTOR_MISSING.of(id);
        }
        return row;
    }

    /** 种子因子 (数据类型/计价单位) 锁改 → PRJ-0064 */
    public void assertFactorEditable(PrjFactorEntity existing) {
        if (existing != null && PricingConfigMapping.seedFactor(OaTexts.text(existing.getCode()))) {
            throw ProjectErrorCode.SEED_CONFIG_LOCKED.of();
        }
    }

    /** 种子因子锁删 → PRJ-0064 */
    public void assertFactorDeletable(PrjFactorEntity row) {
        assertFactorEditable(row);
    }

    /** 因子 code 稳定标识不可改 */
    public void assertFactorCodeLocked(PrjFactorEntity existing, String code) {
        if (existing != null && !code.equals(existing.getCode())) {
            throw ProjectErrorCode.FACTOR_CODE_LOCKED.of();
        }
    }

    /** 因子 code 在册唯一 */
    public void assertFactorCodeFree(String code, Long selfId) {
        long n = factorMapper.selectCount(Wrappers.<PrjFactorEntity>lambdaQuery()
                .eq(PrjFactorEntity::getCode, code)
                .ne(selfId != null, PrjFactorEntity::getId, selfId));
        if (n > 0) {
            throw ProjectErrorCode.FACTOR_CODE_DUP.of(code);
        }
    }

    /** 因子值域字典须有值集 */
    public void assertFactorDict(String dictType) {
        if (!PricingConfigSupport.dictValues(dictRefMapper, dictType).isEmpty()) {
            return;
        }
        throw ProjectErrorCode.FACTOR_DICT_BAD.of(dictType);
    }

    /** 因子被组合模板引用 → 禁删 */
    public void assertFactorNotReferenced(String code) {
        for (PrjComboTemplateEntity t : templateMapper.selectList(
                Wrappers.<PrjComboTemplateEntity>lambdaQuery())) {
            if (!PricingConfigMapping.stringList(t.getFactorCodes()).contains(code)) {
                continue;
            }
            throw ProjectErrorCode.FACTOR_IN_USE.of(code);
        }
    }

    /** 模板行: id 空 → null; 不存在 → PRJ-0059 */
    public PrjComboTemplateEntity templateOrNull(String id) {
        if (!OaTexts.hasText(id)) {
            return null;
        }
        PrjComboTemplateEntity row = templateMapper.selectById(Long.valueOf(OaTexts.trim(id)));
        if (row == null) {
            throw ProjectErrorCode.TEMPLATE_MISSING.of(id);
        }
        return row;
    }

    /** 默认模板「数据类型×单位」锁改/禁另建同名 → PRJ-0064 */
    public void assertTemplateEditable(PrjComboTemplateEntity existing, String name) {
        if (existing != null && PricingConfigMapping.seedTemplate(OaTexts.text(existing.getName()))) {
            throw ProjectErrorCode.SEED_CONFIG_LOCKED.of();
        }
        if (PricingConfigMapping.seedTemplate(name)) {
            throw ProjectErrorCode.SEED_CONFIG_LOCKED.of();
        }
    }

    /** 默认模板锁删 → PRJ-0064 */
    public void assertTemplateDeletable(PrjComboTemplateEntity row) {
        if (PricingConfigMapping.seedTemplate(OaTexts.text(row.getName()))) {
            throw ProjectErrorCode.SEED_CONFIG_LOCKED.of();
        }
    }

    /** 模板名在册唯一 */
    public void assertTemplateNameFree(String name, Long selfId) {
        long n = templateMapper.selectCount(Wrappers.<PrjComboTemplateEntity>lambdaQuery()
                .eq(PrjComboTemplateEntity::getName, name)
                .ne(selfId != null, PrjComboTemplateEntity::getId, selfId));
        if (n > 0) {
            throw ProjectErrorCode.TEMPLATE_NAME_DUP.of(name);
        }
    }

    /** 模板因子集非空且全部在因子池 */
    public void assertFactorsExist(List<String> codes) {
        if (codes.isEmpty()) {
            throw ProjectErrorCode.TEMPLATE_FACTORS_BAD.of(OaConstants.EMPTY);
        }
        for (String code : codes) {
            long n = factorMapper.selectCount(Wrappers.<PrjFactorEntity>lambdaQuery()
                    .eq(PrjFactorEntity::getCode, code));
            if (n == 0) {
                throw ProjectErrorCode.TEMPLATE_FACTORS_BAD.of(code);
            }
        }
    }

    /** 模板被项目一级明细引用 → 禁删 / 禁改因子集 */
    public void assertTemplateNotReferenced(Long templateId) {
        long n = lineMapper.selectCount(Wrappers.<PrjPricingLineEntity>lambdaQuery()
                .eq(PrjPricingLineEntity::getTemplateId, templateId));
        if (n > 0) {
            throw ProjectErrorCode.TEMPLATE_IN_USE.of(String.valueOf(templateId));
        }
    }
}
