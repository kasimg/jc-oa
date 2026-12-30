package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/settleProjectSummary 响应壳 {rows, hiddenColumns}; rows = SettleProjectSummaryView;
 * 供应商会话整键不发时 rows=null (denyBases=supplier)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.SETTLE_PROJECT_SUMMARY})
public record SettleProjectSummaryReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
