package com.jc.oa.customer.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/customerTabs 响应壳 (ADR 0027 工单 03): {rows, hiddenColumns}。
 * hiddenColumns 在 ReadGate 中沿用 customers 的 fieldAcl 口径。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.CUSTOMER_TABS})
public record CustomerTabsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
