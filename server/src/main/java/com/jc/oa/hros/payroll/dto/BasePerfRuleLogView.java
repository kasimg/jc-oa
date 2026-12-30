package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;

/**
 * 基地项目绩效规则变更日志视图 (append-only).
 */
public record BasePerfRuleLogView(
        Long id,
        Long ruleId,
        Long pricingDetailId,
        String projectCode,
        String projectName,
        String stage,
        String dataType,
        String unit,
        String action,
        String actionText,
        Integer versionBefore,
        Integer versionAfter,
        String beforeCycleType,
        BigDecimal beforeFloorQty,
        BigDecimal beforeBasePerf,
        BigDecimal beforeOverUnitPrice,
        String afterCycleType,
        BigDecimal afterFloorQty,
        BigDecimal afterBasePerf,
        BigDecimal afterOverUnitPrice,
        String reason,
        String operatorName,
        String createdAt) {
}
