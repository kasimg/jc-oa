package com.jc.oa.hros.contract.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.contract.ContractConstants;
import java.util.List;
import java.util.Map;

/** GET /api/personnel/contract/records 响应壳 (签订记录, 含已解除/已终止历史)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ContractConstants.KEY_RECORDS})
public record ContractRecordsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
