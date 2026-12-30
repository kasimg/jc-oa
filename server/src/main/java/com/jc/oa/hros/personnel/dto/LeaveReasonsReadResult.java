package com.jc.oa.hros.personnel.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.personnel.PersonnelConstants;
import java.util.List;
import java.util.Map;

/** GET /api/personnel/leave/reasons 响应壳 (离职原因分组字典)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PersonnelConstants.KEY_LEAVE_REASONS})
public record LeaveReasonsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
