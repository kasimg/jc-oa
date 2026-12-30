package com.jc.oa.hros.payroll.dto;

/** 工资条批次行 (确认/异议计数批级聚合; sentAt ISO 串) */
public record PayrollSlipBatchRowView(
        Long id,
        String name,
        Integer statYear,
        Integer statMonth,
        Integer status,
        String statusText,
        String sentAt,
        Integer slipCount,
        Long confirmedCount,
        Long disputedCount,
        String remark) {
}
