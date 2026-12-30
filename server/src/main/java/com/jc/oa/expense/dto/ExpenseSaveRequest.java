package com.jc.oa.expense.dto;

/**
 * POST /api/expense/save 请求 (财务直接登记费用):
 * kind = project 项目专项费用 / pending 待归属费用 / public 公司公共费用 (缺省按是否带项目推断);
 * project = 项目编号 (kind=project 必填); attributionMonth = 费用归属月 yyyy-MM (缺省取发生月份);
 * reim = 可选, 同时关联的项目报销单号 (先报销后补费用/发票场景, 成本只计一次)。
 */
public record ExpenseSaveRequest(String kind, String project, String attributionMonth,
        String occurredOn, String amount, String category, String payee, String remark,
        String paidOn, String paidAmount, String reim) {
}
