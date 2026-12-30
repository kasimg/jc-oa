package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** 基地单人月考勤明细出壳 DTO（GET /api/base-operating/attendance/monthly）。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_ATT_MONTHLY)
public record BaseOperatingAttMonthlyResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
