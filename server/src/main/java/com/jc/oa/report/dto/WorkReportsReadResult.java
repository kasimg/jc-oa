package com.jc.oa.report.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.report.ReportConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/work-report 响应壳: {rows, hiddenColumns, context, access}。
 * ReadGate 壳构造只回 (rows, hiddenColumns); context/access 由端点用闭包带进后两格
 * (context 仅 tab=today 有; 整键不发时 (rows == null) 两格一并置空 —— 供应商基线不该看到任何信息)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ReportConstants.READ_KEY})
public record WorkReportsReadResult(Object rows, Map<String, List<String>> hiddenColumns,
        WorkReportContextView context, WorkReportAccessView access) {
}
