package com.jc.oa.hros.personnel.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.personnel.PersonnelConstants;
import java.util.List;
import java.util.Map;

/** GET /api/personnel/employee-stats 响应壳 (rows = 按 work_status 统计五档计数行集, 剔除放弃入职; 报表口径全公司)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PersonnelConstants.KEY_EMPLOYEE_STATS})
public record EmployeeStatsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
