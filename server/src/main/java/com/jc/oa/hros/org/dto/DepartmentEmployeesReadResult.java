package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/org/department/employees 响应壳 (端点壳约定 {rows, hiddenColumns})。
 * 员工行是部门读面的延伸, 复用 orgDepartments 读键, 不新增读键/权限点。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_DEPARTMENTS})
public record DepartmentEmployeesReadResult(Object rows,
        Map<String, List<String>> hiddenColumns) {
}
