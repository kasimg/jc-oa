package com.jc.oa.flow.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.flow.FlowConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/flowTypes 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B8a 流程三键, 照 B7a/B7b 样板)。行 = FlowTypeView record 直发 (fields/nodes/hooks 动态 JSON 原样透传, 无 @Masked 格)。
 * 挂 @PolicyKey 声明键归属; hiddenColumns 与聚合 envelope columnAcl 同语义。壳本身无被裁字段,
 * filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = FlowConstants.KEY_FLOW_TYPES)
public record FlowTypesReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
