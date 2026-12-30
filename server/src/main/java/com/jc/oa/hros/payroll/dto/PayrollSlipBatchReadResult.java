package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/slip-batch 响应壳 (工资条批详情; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_SLIP_BATCH})
public record PayrollSlipBatchReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 批详情 = 批头 + 批行明细 + 确认统计 */
    public record BatchDetailView(
            Long id,
            String name,
            Integer statYear,
            Integer statMonth,
            Integer status,
            String statusText,
            String sentAt,
            String remark,
            List<SlipRow> slips,
            ConfirmStatistics statistics) {
    }

    /** 批行明细 (员工名拼列; 确认状态词面) */
    public record SlipRow(
            Long id,
            Long employeeId,
            String employeeName,
            BigDecimal grossAmount,
            BigDecimal taxAmount,
            BigDecimal netAmount,
            Integer confirmStatus,
            String confirmStatusText,
            String feedbackText) {
    }

    /** 确认统计 (已确认/有异议/未确认三计数 + 实发合计) */
    public record ConfirmStatistics(
            Long confirmedCount,
            Long disputedCount,
            Long unconfirmedCount,
            BigDecimal netTotal) {
    }
}
