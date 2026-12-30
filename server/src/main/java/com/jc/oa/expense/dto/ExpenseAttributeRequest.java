package com.jc.oa.expense.dto;

/**
 * POST /api/expense/attribute 请求 (待归属费用确认承担方 / 归属更正):
 * id = 费用单号; kind = project 或 public (也允许调整为 pending); project = 目标项目编号;
 * attributionMonth = 目标费用归属月 (空保持原值); reason = 变更原因。
 */
public record ExpenseAttributeRequest(String id, String kind, String project,
        String attributionMonth, String reason) {
}
