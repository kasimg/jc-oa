package com.jc.oa.baseoperating.dto;

/**
 * 基地经营微调记录视图。
 */
public record BaseOperatingAdjustmentView(
        Long id,
        Long baseId,
        String baseName,
        String attributionMonth,
        Long categoryId,
        String categoryName,
        String amount,
        String reason,
        Long operatorId,
        String operatorName,
        String createdAt) {
}
