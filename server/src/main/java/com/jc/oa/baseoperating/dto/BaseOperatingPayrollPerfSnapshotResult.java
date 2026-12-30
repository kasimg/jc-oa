package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** 基地薪酬项目绩效计算依据与封账快照读出壳 DTO（GET /api/base-operating/payroll/perf-snapshot）。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_PAYROLL_PERF_SNAPSHOT)
public record BaseOperatingPayrollPerfSnapshotResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
