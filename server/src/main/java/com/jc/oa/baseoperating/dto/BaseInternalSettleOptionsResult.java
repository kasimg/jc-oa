package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 基地内部结算可选项与挂载计价明细参考量读壳 (GET /api/base-operating/internal-settlement/options)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_INTERNAL_SETTLE_OPTIONS)
public record BaseInternalSettleOptionsResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
