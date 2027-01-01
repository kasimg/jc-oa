package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 基地门户内部结算-审批通过参考完成量出壳 DTO（GET /api/base-portal/internal-settle/approved-yield-ref）。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_PORTAL_INTERNAL_SETTLE_REF)
public record BasePortalInternalSettleRefResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
