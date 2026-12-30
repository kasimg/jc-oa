package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/chart/stat-info 响应壳 (统计卡三值)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_ORG_CHART})
public record OrgChartStatInfoReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
