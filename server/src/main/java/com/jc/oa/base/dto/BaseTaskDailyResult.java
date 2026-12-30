package com.jc.oa.base.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** GET /api/base/task-dailies 响应壳 (键 baseTaskDaily; 日报月历行 (单量))。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BaseConstants.READ_KEY_DAILY})
public record BaseTaskDailyResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
