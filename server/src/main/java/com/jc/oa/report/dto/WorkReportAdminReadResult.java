package com.jc.oa.report.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.report.ReportConstants;
import java.util.List;
import java.util.Map;

/**
 * 工作汇报管理面读端点响应壳 (白名单/授权列表与候选): {rows, hiddenColumns}。
 * 复用域读键 report 过 ReadGate 壳; 管理点闸在 QueryService/Validator 内做。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ReportConstants.READ_KEY})
public record WorkReportAdminReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}