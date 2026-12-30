package com.jc.oa.ai.dto;

/** AI 需求预检/提交逐项问题视图: 字段 + 固定问题码 + 可纠正中文文案。 */
public record AiDemandIssueView(String field, String code, String message) {
}
