package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/report/stats 响应壳 (年度逐月统计; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_REPORT_STATS})
public record PayrollReportStatsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 月统计行 (计薪人数 + 应发/实发 + 调薪次数; 三图: 概况/趋势/调薪共用一份) */
    public record MonthStatRow(
            Integer statMonth,
            Integer headcount,
            BigDecimal grossTotal,
            BigDecimal netTotal,
            Long adjustCount) {
    }
}
