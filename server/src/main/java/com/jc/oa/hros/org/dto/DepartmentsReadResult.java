package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/departments 响应壳 (端点壳约定 {rows, hiddenColumns}; @PolicyKey = policy 生成器输入)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_DEPARTMENTS})
public record DepartmentsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
