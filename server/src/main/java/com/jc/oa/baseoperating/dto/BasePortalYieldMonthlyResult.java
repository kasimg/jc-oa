package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 完成量月报出壳 DTO（GET /api/base-portal/yield-monthly）。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_PORTAL_YIELD_MONTHLY)
public record BasePortalYieldMonthlyResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
