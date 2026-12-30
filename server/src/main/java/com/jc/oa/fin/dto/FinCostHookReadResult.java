package com.jc.oa.fin.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.fin.FinConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/costHook 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B7b 财务域成本五键, 照 B7a 样板)。
 * 挂 @PolicyKey 声明键归属; hiddenColumns 与聚合 envelope columnAcl 同语义。壳本身无被裁字段,
 * filter 回调恒放行。costHook 是复合键 (挂点状态+留痕) <b>非行集</b>: rows 装
 * {@link ExpHookStateView} 单对象 —— 壳形不破例 (能装 rows 壳就装, B7b 裁决), 前端
 * applyCostHook 直吃该对象, 与聚合 toMap 桥逐字节对拍。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = FinConstants.KEY_COST_HOOK)
public record FinCostHookReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
