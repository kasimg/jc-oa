package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** GET /api/base-operating/payroll/pay-batch/candidates 响应壳 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BaseOperatingConstants.READ_KEY_PAYROLL_PAY_CANDIDATES})
public record BaseOperatingPayrollPayCandidatesResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
