package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 基地看板出壳 DTO（GET /api/base-portal/dashboard）。
 * 仅任务负责人及以上角色可见，严禁下发基本工资与实发工资。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_PORTAL_DASHBOARD)
public record BasePortalDashboardResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
