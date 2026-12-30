package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** 基地考勤月报交叉分面出壳 DTO（GET /api/base-operating/attendance/monthlies/facets）。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_ATT_MONTHLIES)
public record BaseOperatingAttMonthliesFacetsResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
