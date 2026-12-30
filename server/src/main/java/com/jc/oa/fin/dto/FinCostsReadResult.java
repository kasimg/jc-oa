package com.jc.oa.fin.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.fin.FinConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/costs 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B7b 财务域成本五键, 照 B7a 样板)。
 * 挂 @PolicyKey 声明键归属; hiddenColumns 与聚合 envelope columnAcl 同语义。壳本身无被裁字段,
 * filter 回调恒放行。行 = {@link FinCostRowView} 注解 View 直出 (amount HIDE money 随行过滤)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = FinConstants.KEY_COSTS)
public record FinCostsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
