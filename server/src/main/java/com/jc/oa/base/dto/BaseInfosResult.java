package com.jc.oa.base.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 基地域读端点响应壳 (六键; ReadGate 出 (rows, hiddenColumns), 附加格端点闭包带进)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BaseConstants.READ_KEY_INFO})
public record BaseInfosResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
