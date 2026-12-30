package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/slip-feedbacks 响应壳 (反馈台账; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_SLIP_FEEDBACKS})
public record PayrollSlipFeedbacksReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 反馈行 (跨批投影: 批年月 + 员工 + 异议内容 + 处理态) */
    public record FeedbackRow(
            Long id,
            Long batchId,
            String batchName,
            Integer statYear,
            Integer statMonth,
            Long employeeId,
            String employeeName,
            BigDecimal netAmount,
            String feedbackText,
            String feedbackAt,
            Boolean feedbackHandled,
            String handledAt) {
    }
}
