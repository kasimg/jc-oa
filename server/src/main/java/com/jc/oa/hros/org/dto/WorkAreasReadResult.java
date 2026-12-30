package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/work-areas 响应壳 (原站 work_area/tree; 空树回 unknown_group 虚拟根)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_WORK_AREAS})
public record WorkAreasReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
