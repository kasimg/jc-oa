package com.jc.oa.hros.adminass.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.adminass.AdminAssetConstants;
import java.util.List;
import java.util.Map;

/** GET /api/adminasset/assets 响应壳 (端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AdminAssetConstants.KEY_ASSETS})
public record AdminAssetsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
