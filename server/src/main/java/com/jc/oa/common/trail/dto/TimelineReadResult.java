package com.jc.oa.common.trail.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;

import java.util.List;
import java.util.Map;

/**
 * GET /api/bizTimeline 响应壳 ({rows, hiddenColumns}): ReadGate 过闸 (项目范围并集 + 供应商 self 白名单),
 * 服务端已按角色做客户敏感单据过滤与字段脱敏; 壳挂 @PolicyKey 声明读键归属。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.BIZ_TIMELINE})
public record TimelineReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
