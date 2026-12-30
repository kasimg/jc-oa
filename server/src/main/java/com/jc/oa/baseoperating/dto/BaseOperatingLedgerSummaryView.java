package com.jc.oa.baseoperating.dto;

/**
 * 基地经营台账分列汇总（严格分列，不计算或暴露基地经营结余）。
 */
public record BaseOperatingLedgerSummaryView(
        String internalSettlementTotal,
        String payrollSealedTotal,
        String payrollPaidBatchTotal,
        String payableApprovedTotal,
        String netPaidTotal,
        String filingTotal,
        String adjustmentTotal,
        int recordCount) {
}
