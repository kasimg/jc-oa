package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/positions/options 响应壳 (数据源单源刀读键; rows = List<OrgPositionOptionView>)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_POSITION_OPTIONS})
public record OrgPositionOptionsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
