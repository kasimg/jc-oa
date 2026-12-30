package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;

/**
 * 基地项目绩效规则视图 (含已挂载执行计价明细与当前规则配置).
 */
public record BasePerfRuleView(
        Long id,
        Long pricingDetailId,
        Long projectId,
        String projectCode,
        String projectName,
        String stage,
        String dataType,
        String unit,
        String queue,
        boolean detailDisabled,
        boolean mounted,
        BigDecimal baseApPrice,
        boolean configured,
        String cycleType,
        String cycleTypeText,
        BigDecimal floorQty,
        BigDecimal basePerf,
        BigDecimal overUnitPrice,
        Integer version,
        String updatedByName,
        String updatedAt) {
}
