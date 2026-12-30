package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.dto.ComboTemplateView;
import com.jc.oa.project.dto.CustomerStageView;
import com.jc.oa.project.dto.FactorView;
import com.jc.oa.project.dto.PricingConfigBaseOptionView;
import com.jc.oa.project.dto.PricingConfigView;
import com.jc.oa.project.entity.PrjComboTemplateEntity;
import com.jc.oa.project.entity.PrjCustomerStageEntity;
import com.jc.oa.project.entity.PrjFactorEntity;
import com.jc.oa.project.mapper.PrjBaseRefMapper;
import com.jc.oa.project.mapper.PrjComboTemplateMapper;
import com.jc.oa.project.mapper.PrjCustomerStageMapper;
import com.jc.oa.project.mapper.PrjFactorMapper;
import com.jc.oa.project.mapping.PricingConfigMapping;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 环节计价配置面读服务: 客户环节字典 / 因子池 / 组合模板库 / 可挂载基地全量快照。
 * 纯读 (类级 readOnly), 排序 sort_no ASC → id ASC。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ProjectPricingConfigQueryService {

    private final PrjCustomerStageMapper stageMapper;
    private final PrjFactorMapper factorMapper;
    private final PrjComboTemplateMapper templateMapper;
    private final PrjBaseRefMapper baseRefMapper;
    private final RoleViewSource roleViews;

    public PricingConfigView snapshot() {
        return new PricingConfigView(customerStages(), factors(), templates(), operatingBases());
    }

    public List<PricingConfigBaseOptionView> operatingBases() {
        if (roleViews.current().supplierSession()) {
            return List.of();
        }
        return baseRefMapper.allBases().stream()
                .filter(b -> Integer.valueOf(ProjectConstants.BASE_STATUS_ENABLED).equals(b.status())
                        && Boolean.TRUE.equals(b.operatingEnabled()))
                .map(b -> new PricingConfigBaseOptionView(String.valueOf(b.id()),
                        OaTexts.text(b.code()), OaTexts.text(b.name())))
                .toList();
    }

    public List<CustomerStageView> customerStages() {
        return stageMapper.selectList(Wrappers.<PrjCustomerStageEntity>lambdaQuery()
                        .orderByAsc(PrjCustomerStageEntity::getSortNo)
                        .orderByAsc(PrjCustomerStageEntity::getId))
                .stream().map(PricingConfigMapping::stageView).toList();
    }

    public List<FactorView> factors() {
        return factorMapper.selectList(Wrappers.<PrjFactorEntity>lambdaQuery()
                        .orderByAsc(PrjFactorEntity::getSortNo)
                        .orderByAsc(PrjFactorEntity::getId))
                .stream().map(PricingConfigMapping::factorView).toList();
    }

    public List<ComboTemplateView> templates() {
        return templateMapper.selectList(Wrappers.<PrjComboTemplateEntity>lambdaQuery()
                        .orderByAsc(PrjComboTemplateEntity::getSortNo)
                        .orderByAsc(PrjComboTemplateEntity::getId))
                .stream().map(PricingConfigMapping::templateView).toList();
    }
}
