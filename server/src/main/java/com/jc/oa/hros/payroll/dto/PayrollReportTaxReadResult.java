package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/report/tax-year 响应壳 (年度个税; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_REPORT_TAX})
public record PayrollReportTaxReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 员工年度行 (计薪月数 + 三金额累计) */
    public record TaxRow(
            Long id,
            String employeeName,
            Integer monthCount,
            BigDecimal grossTotal,
            BigDecimal taxTotal,
            BigDecimal netTotal) {
    }
}
