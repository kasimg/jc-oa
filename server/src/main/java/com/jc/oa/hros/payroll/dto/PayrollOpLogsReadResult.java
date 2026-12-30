package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/op-logs 响应壳 (操作记录分页; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_OP_LOGS})
public record PayrollOpLogsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
