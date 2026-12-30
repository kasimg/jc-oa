package com.jc.oa.hros.contract.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.contract.EcontractConstants;
import java.util.List;
import java.util.Map;

/** GET /api/econtract/contracts 响应壳 (端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {EcontractConstants.KEY_CONTRACTS})
public record EcontractsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
