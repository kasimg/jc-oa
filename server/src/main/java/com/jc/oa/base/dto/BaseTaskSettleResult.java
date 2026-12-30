package com.jc.oa.base.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** GET /api/base/task-settles 响应壳 (键 baseTaskSettle; 各月量结含人明细)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BaseConstants.READ_KEY_SETTLE})
public record BaseTaskSettleResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
