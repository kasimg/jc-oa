package com.jc.oa.demand.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.demand.DemandConstants;
import java.util.List;
import java.util.Map;

/** GET /api/demand/facets 响应壳 (rows = TableFacetResult)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {DemandConstants.READ_KEY})
public record DemandFacetsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
