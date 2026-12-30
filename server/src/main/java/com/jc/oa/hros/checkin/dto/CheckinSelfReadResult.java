package com.jc.oa.hros.checkin.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.checkin.CheckinConstants;
import java.util.List;
import java.util.Map;

/** GET /api/checkin/self 响应壳 (rows = CheckinSelfView, 行恒「当前会话自己」)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {CheckinConstants.KEY_SELF})
public record CheckinSelfReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
