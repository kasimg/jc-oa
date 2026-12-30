package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/templates/options 响应壳 (数据源单源刀读键; rows = List<PayrollTemplateView>)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_TEMPLATE_OPTIONS})
public record PayrollTemplateOptionsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
