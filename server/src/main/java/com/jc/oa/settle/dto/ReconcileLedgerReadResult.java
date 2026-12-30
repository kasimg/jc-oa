package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleReconcileConstants;
import java.util.List;
import java.util.Map;

/** GET /api/reconcileLedger 响应壳 {rows, hiddenColumns}; 读键 reconcileLedger (scope=mine 项目并集裁行, 供应商整键不发) */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleReconcileConstants.KEY_LEDGER)
public record ReconcileLedgerReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
