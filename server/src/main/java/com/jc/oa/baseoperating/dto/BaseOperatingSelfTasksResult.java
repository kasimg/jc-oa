package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 员工自助：本人基地经营任务读壳 (GET /api/base-operating/self-tasks)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_SELF_TASKS)
public record BaseOperatingSelfTasksResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
