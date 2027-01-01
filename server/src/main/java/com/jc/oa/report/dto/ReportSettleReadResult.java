package com.jc.oa.report.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.report.ReportConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/report-settle 响应壳 (读键 reportSettle): rows = 单考勤组周期月结算视图 (一元),
 * hiddenColumns 由 ReadGate 装配。行形状见 {@link ReportSettleMonthView}。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ReportConstants.READ_KEY_SETTLE})
public record ReportSettleReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}