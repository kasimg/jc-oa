package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/positions/facets 响应壳 (rows = TableFacetResult)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_POSITIONS})
public record OrgPositionFacetsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
