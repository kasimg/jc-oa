package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/slip-stats 响应壳 (发放统计; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_SLIP_STATS})
public record PayrollSlipStatsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 月统计行 (原站 statistic.month 形态: 每月发放/确认/异议/未确认计数) */
    public record MonthStatRow(
            Integer statYear,
            Integer statMonth,
            Long batchCount,
            Long slipCount,
            Long confirmedCount,
            Long disputedCount,
            Long unconfirmedCount) {
    }
}
