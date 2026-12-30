package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/monthly-edit-log 响应壳 (行级编辑留痕; C-2 贴片刀, 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_MONTHLY_EDIT_LOG})
public record PayrollMonthlyEditLogsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
