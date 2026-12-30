package com.jc.oa.hros.approval.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.approval.ApprovalConstants;
import java.util.List;
import java.util.Map;

/** GET /api/approval/routes 响应壳 (端点壳约定 {rows, hiddenColumns}; rows = 路由规则行列表)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ApprovalConstants.KEY_ROUTES})
public record ApprovalRoutesReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
