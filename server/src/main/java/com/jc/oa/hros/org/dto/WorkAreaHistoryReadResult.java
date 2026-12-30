package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/work-area/history 响应壳 (留痕与区域树同属组织查看权限, 复用 orgWorkAreas 读键)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_WORK_AREAS})
public record WorkAreaHistoryReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
