package com.jc.oa.kbfile.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.kbfile.KbFileConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/kbfile/assign-options 响应壳 ({rows, hiddenColumns}; rows = KbFileAssignOptionsView)。
 * 读键 kbfileAssignOptions: 内部菜单数据, denyBases=[supplier] 同 kbfiles 口径。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {KbFileConstants.KEY_ASSIGN_OPTIONS})
public record KbFileAssignOptionsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}