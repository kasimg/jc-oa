package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** GET /api/settleSupplierBalances 响应壳 {rows, hiddenColumns}; 无权角色整键不发时 rows=null */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.SETTLE_SUPPLIER_BALANCES)
public record SettleSupplierBalancesReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
