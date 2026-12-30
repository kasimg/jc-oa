package com.jc.oa.hros.personnel.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.personnel.PersonnelConstants;
import java.util.List;
import java.util.Map;

/** 员工详情单块响应壳 (rows = 65/63/56/21/18/5 键的行映射)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PersonnelConstants.KEY_EMPLOYEE})
public record PersonnelProfileReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
