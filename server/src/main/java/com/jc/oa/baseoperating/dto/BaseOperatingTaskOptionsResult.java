package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 基地经营任务建任务可选项读壳 (GET /api/base-operating/tasks/options)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_TASK_OPTIONS)
public record BaseOperatingTaskOptionsResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
