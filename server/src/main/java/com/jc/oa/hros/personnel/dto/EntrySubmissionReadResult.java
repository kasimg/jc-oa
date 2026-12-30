package com.jc.oa.hros.personnel.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.personnel.PersonnelConstants;
import java.util.List;
import java.util.Map;

/** GET /api/personnel/intent/entry-submission 响应壳 (rows 0~1 行: 已提交才有行)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PersonnelConstants.KEY_ENTRY_SUBMISSION})
public record EntrySubmissionReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
