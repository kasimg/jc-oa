package com.jc.oa.project.dto;

import java.util.List;

/** 环节计价配置面聚合读 ({customerStages[],factors[],templates[],operatingBases[]})。 */
public record PricingConfigView(List<CustomerStageView> customerStages, List<FactorView> factors,
        List<ComboTemplateView> templates, List<PricingConfigBaseOptionView> operatingBases) {

    public PricingConfigView(List<CustomerStageView> customerStages, List<FactorView> factors,
            List<ComboTemplateView> templates) {
        this(customerStages, factors, templates, List.of());
    }
}
