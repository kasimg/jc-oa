package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 统一审批台-任务审批出壳 DTO（GET /api/base-portal/approvals/tasks）。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_PORTAL_APPROVAL_TASKS)
public record BasePortalApprovalTasksResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
