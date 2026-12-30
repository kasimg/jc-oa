package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/position/history 响应壳 (岗位留痕与岗位列表同属岗位查看权限, 复用 orgPositions 读键)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_POSITIONS})
public record PositionHistoryReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
