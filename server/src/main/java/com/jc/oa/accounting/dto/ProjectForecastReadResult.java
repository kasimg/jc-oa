package com.jc.oa.accounting.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** GET /api/projectForecast 响应壳 {rows, hiddenColumns} (读键 projectForecast, scope=mine 项目并集裁行) */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ProjectAccountingConstants.KEY_FORECAST)
public record ProjectForecastReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
