package com.jc.oa.hros.approval.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import java.util.List;
import java.util.Map;

/** GET /api/approval/base/candidates 响应壳 (基地业务组件候选窄端点; 登录即可读)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ApprovalCtrlConstants.KEY_BASE_CANDIDATES})
public record ApprovalBaseCandidatesReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}