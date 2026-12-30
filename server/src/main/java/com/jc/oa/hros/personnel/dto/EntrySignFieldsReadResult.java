package com.jc.oa.hros.personnel.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.personnel.PersonnelConstants;
import java.util.List;
import java.util.Map;

/** GET /api/personnel/entry-sign/fields 响应壳 (只读配置, rows 直接是分块数组)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PersonnelConstants.KEY_ENTRY_SIGN_FIELDS})
public record EntrySignFieldsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
