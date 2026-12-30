package com.jc.oa.expense.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.expense.ExpenseConstants;
import java.util.List;

/**
 * GET /api/expenses 行与写端点回读行 (同形): id = 费用单号;
 * kind = 状态词 (项目专项费用/待归属费用/公司公共费用), kindCode = project/pending/public;
 * amount/paidAmount 以十进制字符串下发 (ADR 0005); vouchers/logs 随行.
 * scope=mine 行裁按 rowProj() 返回的项目编号 (待归属/公共行 project='' 仅 scope=all 可见).
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ExpenseConstants.KEY_EXPENSES)
public record ExpenseRowView(String id, String kind, String kindCode, String project, String projName,
        String attributionMonth, String occurredOn, String amount, String category, String payee,
        String remark, String paidOn, String paidAmount, int version,
        List<ExpenseVoucherView> vouchers, List<ExpenseLogView> logs) implements RowProjView {

    @Override
    public Object rowProj() {
        return project;
    }
}
