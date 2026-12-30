package com.jc.oa.accounting.dto;

/**
 * 经营核算人工确认项请求: item=revenue/supplier_cost/other_expense; basis 确认依据必填。
 * 用于无相应业务发生时明确确认「已确认/无此项」, 与前两者共同决定经营核算状态。
 */
public record AccountingConfirmRequest(String project, String item, String basis) {
}
