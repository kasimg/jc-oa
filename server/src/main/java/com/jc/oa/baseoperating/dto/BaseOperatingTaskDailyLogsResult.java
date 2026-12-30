package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 基地经营任务日报单格修改留痕读壳 (GET /api/base-operating/tasks/daily-logs)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_TASK_DAILY_LOGS)
public record BaseOperatingTaskDailyLogsResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
