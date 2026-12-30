package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/pay-batch 响应壳 (发放批详情; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_PAY_BATCH})
public record PayrollPayBatchReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 批详情 = 批行 + 批行明细 + 发放统计 */
    public record BatchDetailView(
            Long id,
            String name,
            Integer statYear,
            Integer statMonth,
            Integer status,
            String statusText,
            String payDate,
            String remark,
            List<SlipRow> slips,
            PayStatistics statistics) {
    }

    /** 批行明细 (员工名拼列; 列值快照逐项) */
    public record SlipRow(
            Long id,
            Long employeeId,
            String employeeName,
            String wageCardNo,
            String bankName,
            BigDecimal grossAmount,
            BigDecimal taxAmount,
            BigDecimal netPay) {
    }

    /** 发放统计 (本次发放/剩余待发放/总计薪; 原站 payoff.create 统计三词面) */
    public record PayStatistics(
            BigDecimal batchNet,
            BigDecimal remainingNet,
            BigDecimal confirmedTotal) {
    }
}
