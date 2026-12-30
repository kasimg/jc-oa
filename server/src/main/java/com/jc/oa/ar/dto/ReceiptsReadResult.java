package com.jc.oa.ar.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.ar.ArConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/receipts 响应壳 (B1a 端点壳约定: {rows, hiddenColumns})。
 * 读键 receipts: scope=mine 按项目并集裁行; 供应商会话整键不发。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ArConstants.KEY_RECEIPTS})
public record ReceiptsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
