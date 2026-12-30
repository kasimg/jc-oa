package com.jc.oa.hros.approval.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.approval.ApprovalConstants;
import java.util.List;
import java.util.Map;

/** GET /api/approval/mine/facets 响应壳 (rows = TableFacetResult)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ApprovalConstants.KEY_MINE})
public record ApprovalMineFacetsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
