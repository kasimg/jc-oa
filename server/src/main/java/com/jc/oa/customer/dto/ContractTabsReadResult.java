package com.jc.oa.customer.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.customer.CustomerConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/contractTabs 响应壳 (ADR 0027 工单 04): {rows, hiddenColumns};
 * 行 = ContractView (同 /api/contracts), 按签在服务内判点并裁行;
 * hiddenColumns 沿用 contracts 口径 (ReadGate 键映射)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {CustomerConstants.KEY_CONTRACT_TABS})
public record ContractTabsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
