package com.jc.oa.hros.approval.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.approval.ApprovalConstants;
import java.util.List;
import java.util.Map;

/** GET /api/approval/handled 响应壳 (rows = PageView<ApprovalHandledRowView>)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ApprovalConstants.KEY_HANDLED})
public record ApprovalHandledReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
