package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/self/slips 响应壳 (门户我的工资条; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_SELF_SLIPS})
public record PayrollSelfSlipsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 本人工资条行 (仅已发送批; 列值快照逐项 + 确认状态词面) */
    public record SelfSlipRow(
            Long id,
            Long batchId,
            Integer statYear,
            Integer statMonth,
            BigDecimal grossAmount,
            BigDecimal taxAmount,
            BigDecimal netAmount,
            List<SlipItem> items,
            Integer confirmStatus,
            String confirmStatusText,
            String feedbackText) {
    }

    /** 列值快照项 (照月度单列值形态) */
    public record SlipItem(Long itemId, String itemName, BigDecimal amount) {
    }
}
