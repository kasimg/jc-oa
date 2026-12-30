package com.jc.oa.customer.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.customer.CustomerConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/contracts 响应壳 ({rows, hiddenColumns}; B2 样板批) —— 键归属声明与注解形态依据
 * 同 {@link CustomersReadResult}。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {CustomerConstants.KEY_CONTRACTS})
public record CustomerContractsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
