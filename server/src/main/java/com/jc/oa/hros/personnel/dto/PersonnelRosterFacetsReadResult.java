package com.jc.oa.hros.personnel.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.personnel.PersonnelConstants;
import java.util.List;
import java.util.Map;

/** GET /api/personnel/roster/facets 响应壳 (rows = TableFacetResult)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PersonnelConstants.KEY_EMPLOYEES})
public record PersonnelRosterFacetsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
