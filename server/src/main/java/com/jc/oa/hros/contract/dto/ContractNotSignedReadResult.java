package com.jc.oa.hros.contract.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.contract.ContractConstants;
import java.util.List;
import java.util.Map;

/** GET /api/personnel/contract/not-signed 响应壳。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ContractConstants.KEY_NOT_SIGNED})
public record ContractNotSignedReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
