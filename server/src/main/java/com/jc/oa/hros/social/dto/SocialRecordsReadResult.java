package com.jc.oa.hros.social.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.social.SocialConstants;
import java.util.List;
import java.util.Map;

/** GET /api/social/records 响应壳 (端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {SocialConstants.KEY_RECORDS})
public record SocialRecordsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
