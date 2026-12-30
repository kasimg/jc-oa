package com.jc.oa.expense.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.expense.ExpenseConstants;
import java.util.List;
import java.util.Map;

/** GET /api/expenses 响应壳 (ReadGate 过闸; {rows, hiddenColumns}) */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ExpenseConstants.KEY_EXPENSES)
public record ExpensesReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
