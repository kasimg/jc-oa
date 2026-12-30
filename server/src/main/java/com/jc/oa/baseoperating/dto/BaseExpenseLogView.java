package com.jc.oa.baseoperating.dto;

/**
 * 基地支出操作留痕视图行。
 */
public record BaseExpenseLogView(
        Long id,
        String action,
        String actionText,
        String operatorName,
        String reason,
        String createdAt,
        String beforeJson,
        String afterJson) {
}
