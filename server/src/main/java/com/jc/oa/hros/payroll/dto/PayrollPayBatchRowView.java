package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;

/** 发放批次行 (人数/三合计批级聚合; payDate ISO 串) */
public record PayrollPayBatchRowView(
        Long id,
        String name,
        Integer statYear,
        Integer statMonth,
        Integer status,
        String statusText,
        Integer employeeCount,
        BigDecimal totalNet,
        String payDate,
        String createdAt) {
}
