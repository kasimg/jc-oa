package com.jc.oa.hros.approval.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.approval.ApprovalConstants;
import java.util.List;
import java.util.Map;

/** GET /api/approval/patchcard/usage 响应壳 (rows = ApprovalPatchCardUsageView 单对象; 登录即可读)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ApprovalConstants.KEY_PATCH_CARD_USAGE})
public record ApprovalPatchCardUsageReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}