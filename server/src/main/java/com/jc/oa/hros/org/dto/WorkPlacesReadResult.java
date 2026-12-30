package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/work-places 响应壳 (原站 work_place/list 全量行集, 分页见沙箱读形状裁量)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_WORK_PLACES})
public record WorkPlacesReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
