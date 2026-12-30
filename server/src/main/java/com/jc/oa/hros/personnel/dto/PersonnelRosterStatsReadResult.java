package com.jc.oa.hros.personnel.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.personnel.PersonnelConstants;
import java.util.List;
import java.util.Map;

/** GET /api/personnel/roster/stats 响应壳 (rows = PersonnelRosterStatsView, 复用统计读键)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PersonnelConstants.KEY_EMPLOYEE_STATS})
public record PersonnelRosterStatsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
