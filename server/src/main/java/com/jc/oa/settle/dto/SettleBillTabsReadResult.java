package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/settleBillTabs 响应壳 ({rows, hiddenColumns})。
 * FieldAclPropertyFilter 要求脱敏 DTO 的 @PolicyKey 单键，故从 SettleBillsReadResult 拆出。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.SETTLE_BILL_TABS})
public record SettleBillTabsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
