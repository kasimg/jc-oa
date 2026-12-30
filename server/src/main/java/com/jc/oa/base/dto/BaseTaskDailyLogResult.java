package com.jc.oa.base.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** GET /api/base/task-daily-log 响应壳 (键 baseTaskDailyLog; ▲历史浮层懒加载)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BaseConstants.READ_KEY_DAILY_LOG})
public record BaseTaskDailyLogResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
