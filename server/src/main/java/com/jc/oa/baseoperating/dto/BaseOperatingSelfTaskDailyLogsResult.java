package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 员工自助：本人单格日报修改/代改留痕读壳 (GET /api/base-operating/self-tasks/daily-logs)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_SELF_TASK_DAILY_LOGS)
public record BaseOperatingSelfTaskDailyLogsResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
