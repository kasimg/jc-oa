package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleOperatingConstants;
import java.util.List;
import java.util.Map;

/** GET /api/operatingOverview 与 /api/operatingSummary 响应壳 {rows, hiddenColumns} (读键 operatingOverview) */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleOperatingConstants.KEY_OVERVIEW)
public record OperatingOverviewReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
