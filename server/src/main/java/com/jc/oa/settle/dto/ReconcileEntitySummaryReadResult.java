package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleReconcileConstants;
import java.util.List;
import java.util.Map;

/** GET /api/reconcileEntitySummary 响应壳 {rows, hiddenColumns}; 读键 reconcileEntitySummary (scope=serverFiltered, 供应商整键不发) */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleReconcileConstants.KEY_ENTITY_SUMMARY)
public record ReconcileEntitySummaryReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
