package com.jc.oa.project.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/projects 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B3 项目域, 照 B2 样板)。
 * 挂 @PolicyKey 声明键归属 —— ArchUnit 钉 B 的判定面; hiddenColumns 与聚合 envelope
 * columnAcl 同语义 (无隐藏列 = 空 Map)。壳本身无被裁字段, rows/hiddenColumns 两键不在
 * fieldAcl 登记内, filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.PROJECTS})
public record ProjectsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
