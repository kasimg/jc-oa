package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleReconcileConstants;
import java.util.List;
import java.util.Map;

/** GET /api/reconcileLedgerDetail 响应壳 {rows, hiddenColumns}; 读键与台账共用 reconcileLedger (同一权限/范围/脱敏) */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleReconcileConstants.KEY_LEDGER)
public record ReconcileLedgerDetailReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
