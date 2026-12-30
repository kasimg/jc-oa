package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** 基地日级调整留痕出壳 DTO（GET /api/base-operating/attendance/daily-adjust/logs）。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_ATT_DAILY_ADJUST_LOGS)
public record BaseOperatingAttDailyAdjustLogsResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
