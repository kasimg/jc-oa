package com.jc.oa.pricinghistory.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import java.util.List;
import java.util.Map;

/** GET /api/pricingHistory 响应壳: {rows, hiddenColumns}; 不可读基线整键不发 (rows=null). */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = PricingHistoryConstants.READ_KEY)
public record PricingHistoryReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
