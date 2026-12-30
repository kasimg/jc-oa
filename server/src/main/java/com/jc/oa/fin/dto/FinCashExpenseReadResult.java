package com.jc.oa.fin.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.fin.FinConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/finCashExpense 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; 看板后台化聚合键,
 * 照 B7a 样板)。挂 @PolicyKey 声明键归属; rows = 两腿行 + 核销合计行混装清单
 * ({@link FinCashExpenseRowView}, scope=mine 行裁链对整表生效)。壳本身无被裁字段,
 * filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = FinConstants.KEY_FIN_CASH_EXPENSE)
public record FinCashExpenseReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
