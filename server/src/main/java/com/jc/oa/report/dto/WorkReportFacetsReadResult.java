package com.jc.oa.report.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.report.ReportConstants;
import java.util.List;
import java.util.Map;

/** GET /api/work-report/facets 响应壳 (rows = TableFacetResult)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ReportConstants.READ_KEY})
public record WorkReportFacetsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
