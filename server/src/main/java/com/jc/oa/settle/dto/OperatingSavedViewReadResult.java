package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleOperatingConstants;
import java.util.List;
import java.util.Map;

/** GET /api/operatingSavedViews 响应壳 {rows, hiddenColumns} (读键 operatingSavedViews, 仅当前会话用户行) */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleOperatingConstants.KEY_SAVED_VIEWS)
public record OperatingSavedViewReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
