package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** 基地月度计薪行级留痕出壳 DTO（GET /api/base-operating/payroll/monthly-edit-log）。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLY_EDIT_LOG)
public record BaseOperatingPayrollMonthlyEditLogResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
