package com.jc.oa.reconcile.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.reconcile.ReconcileConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/reconInvoiceDiffs 响应壳 ({rows, hiddenColumns}): ReadGate 过闸 (scope=mine 项目并集裁行,
 * 供应商整键不发), 壳挂 @PolicyKey 声明读键归属; 服务内按角色裁非金额身份并做脱敏。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ReconcileConstants.KEY_DIFFS})
public record ReconInvoiceDiffsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
