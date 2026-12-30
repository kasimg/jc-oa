package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/slip-batches 响应壳 (工资条批分页; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_SLIP_BATCHES})
public record PayrollSlipBatchesReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
