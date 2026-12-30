package com.jc.oa.baseoperating.dto;

import java.math.BigDecimal;

/**
 * 基地经营台账明细行视图（聚合内部结算/基地薪酬组与发放批汇总/需付款支出/仅备案支出/经营微调；严禁含逐人工资字段）。
 */
public record BaseOperatingLedgerRecordView(
        String recordKey,
        String recordType,
        String recordTypeText,
        Long sourceId,
        Long baseId,
        String baseName,
        String attributionMonth,
        Long categoryId,
        String categoryName,
        String code,
        String title,
        BigDecimal amount,
        BigDecimal netPaid,
        BigDecimal diffAmount,
        String status,
        String statusText,
        Integer headcount,
        BigDecimal grossTotal,
        BigDecimal taxTotal,
        Integer sealVersion,
        String payDate,
        String projectCode,
        Boolean needPayment,
        Boolean voided,
        Boolean followUpStopped,
        String operatorName,
        String occurredAt,
        String remark) {
}
