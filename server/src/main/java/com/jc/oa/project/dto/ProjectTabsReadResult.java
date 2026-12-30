package com.jc.oa.project.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/projectTabs 响应壳 (数据域页签权限 2026-12-17): {rows, hiddenColumns}; 行 = ProjectRowView
 * (同 /api/projects), 按签在服务内裁行 + 判点; hiddenColumns 沿用 projects 口径 (ReadGate 键映射)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.PROJECT_TABS})
public record ProjectTabsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
