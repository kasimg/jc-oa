package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/employee-labels 响应壳 (原站 employee_label_list 全量行集)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_EMPLOYEE_LABELS})
public record EmployeeLabelsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
