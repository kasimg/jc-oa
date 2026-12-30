package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 财务 AP 基地支出付款待办出壳 DTO（GET /api/base-operating/expense/ap-todo）。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_EXPENSE_AP_TODO)
public record BaseOperatingExpenseApTodoResult(
        Object rows,
        Map<String, List<String>> hiddenColumns,
        String approvedTotal,
        String netPaidTotal,
        String diffTotal,
        int activeTodoCount) {
}
