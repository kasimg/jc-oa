package com.jc.oa.reconcile.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.reconcile.ReconcileConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/reconcileExceptions 与 /reconcileExceptionDetail 响应壳 ({rows, hiddenColumns}):
 * 列表/详情共用读键 reconcileExceptions (同一权限点/数据范围/字段脱敏/项目并集裁行; 供应商整键不发)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ReconcileConstants.KEY_EXCEPTIONS})
public record ReconcileExceptionsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
