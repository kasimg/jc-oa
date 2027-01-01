package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 员工中心主页出壳 DTO（GET /api/base-portal/employee-home）。
 * 严禁下发他人绩效金额与基本工资/实发工资。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_PORTAL_EMPLOYEE_HOME)
public record BasePortalEmployeeHomeResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
