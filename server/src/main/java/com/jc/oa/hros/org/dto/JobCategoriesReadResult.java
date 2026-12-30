package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/** GET /api/org/job-categories 响应壳。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_JOB_CATEGORIES})
public record JobCategoriesReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
