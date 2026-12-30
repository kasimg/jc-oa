package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/monthlies/periods 响应壳 (筛选联动刀读键 = payrollMonthlies; rows = List<PayrollMonthlyPeriodView>)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_MONTHLIES})
public record PayrollMonthlyPeriodsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}