package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/settlements 响应壳 (离职结算分页; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_SETTLEMENTS})
public record PayrollSettlementsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 结算分页出参形状 (total + 页参回显 + rows) */
    public record SettlementPageView(
            long total,
            long page,
            long size,
            List<SettlementRow> rows) {
    }

    /** 结算行 (入职/转正/离职日期列拼自员工投影, 原站 archives.terminationDetail 列形态) */
    public record SettlementRow(
            Long id,
            Long employeeId,
            String employeeName,
            String hireDate,
            String formalDate,
            String leaveDate,
            String settlementDate,
            BigDecimal totalAmount,
            String remark) {
    }
}
