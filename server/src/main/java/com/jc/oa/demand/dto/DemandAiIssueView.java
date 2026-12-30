package com.jc.oa.demand.dto;

/** AI 需求预检/提交逐项问题视图 (字段 + 问题码 + 可纠正中文文案)。 */
public record DemandAiIssueView(String field, String code, String message) {
}
