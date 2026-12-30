package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 账号基地访问范围配置视图出壳 DTO（GET /api/base-operating/user-scope）。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_USER_SCOPE)
public record BaseOperatingUserScopeResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
