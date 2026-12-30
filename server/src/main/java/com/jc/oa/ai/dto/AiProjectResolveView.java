package com.jc.oa.ai.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** AI 项目检索结果壳 (读键 projects 收窄壳, 带 hiddenColumns)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.PROJECTS)
public record AiProjectResolveView(int total, List<AiProjectResolveItemView> items,
        Map<String, List<String>> hiddenColumns) {
}
