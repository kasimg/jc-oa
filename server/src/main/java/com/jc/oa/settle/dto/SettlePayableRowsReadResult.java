package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** GET /api/settlePayableRows 响应壳 {rows, hiddenColumns}; 供应商会话整键不发时 rows=null */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.SETTLE_PAYABLE_ROWS)
public record SettlePayableRowsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
