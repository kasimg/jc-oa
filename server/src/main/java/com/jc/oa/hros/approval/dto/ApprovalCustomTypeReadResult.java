package com.jc.oa.hros.approval.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.approval.ApprovalConstants;
import java.util.List;
import java.util.Map;

/** GET /api/approval/customtype 响应壳 (rows = 全量自定义类型, 无分页; 登录即可读)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ApprovalConstants.KEY_CUSTOM_TYPE})
public record ApprovalCustomTypeReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
