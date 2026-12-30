package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/report/monthly-summary 响应壳 (月度工资汇总; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_REPORT_MONTHLY})
public record PayrollReportMonthlyReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 组汇总行 (人数 + 三金额合计) */
    public record SummaryRow(
            Long id,
            String groupName,
            Integer headcount,
            BigDecimal grossTotal,
            BigDecimal taxTotal,
            BigDecimal netTotal) {
    }
}
