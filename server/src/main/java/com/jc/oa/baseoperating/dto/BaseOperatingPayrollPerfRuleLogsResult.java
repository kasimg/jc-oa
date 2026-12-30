package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** 基地项目绩效规则变更日志读出壳 DTO（GET /api/base-operating/payroll/perf-rule-logs）。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_PAYROLL_PERF_RULE_LOGS)
public record BaseOperatingPayrollPerfRuleLogsResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
