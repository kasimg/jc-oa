package com.jc.oa.base.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** GET /api/base/task-view 响应壳 (键 baseTaskView; 详情 = 任务行(计价组合/保底量)+成员+量结留痕+各月量结)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BaseConstants.READ_KEY_VIEW})
public record BaseTaskViewResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
