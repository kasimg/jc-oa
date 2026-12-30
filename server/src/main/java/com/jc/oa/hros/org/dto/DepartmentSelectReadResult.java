package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/department/select-search 响应壳 (平铺 + 全路径; 与部门树共用组织查看读键)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_DEPARTMENTS})
public record DepartmentSelectReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
