package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 基地经营微调列表出壳 DTO（GET /api/base-operating/adjustment/list）。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_ADJUSTMENTS)
public record BaseOperatingAdjustmentsResult(
        Object rows,
        Map<String, List<String>> hiddenColumns,
        String adjustmentTotal) {
}
