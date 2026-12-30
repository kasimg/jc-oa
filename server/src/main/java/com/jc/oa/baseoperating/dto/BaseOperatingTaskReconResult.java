package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 基地经营任务考勤与日报并排核对读壳 (GET /api/base-operating/tasks/reconciliation)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_TASK_RECON)
public record BaseOperatingTaskReconResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
