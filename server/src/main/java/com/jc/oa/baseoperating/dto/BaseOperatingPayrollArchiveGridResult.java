package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.dto.PayrollArchiveGridReadResult;
import java.util.List;
import java.util.Map;

/** 基地个人定薪基准值表格出壳 DTO（GET /api/base-operating/payroll/archive-grid）。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_PAYROLL_ARCHIVE_GRID)
public record BaseOperatingPayrollArchiveGridResult(
        Object rows,
        Map<String, List<String>> hiddenColumns,
        List<PayrollArchiveGridReadResult.GridColumn> columns,
        Boolean monthLocked,
        String csvText) {
}
