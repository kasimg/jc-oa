package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/employee-labels/{id}/employees 响应壳 (挂人抽屉预勾选; rows = 员工 id 字符串列表)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_EMPLOYEE_LABELS})
public record EmployeeLabelEmployeesReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
