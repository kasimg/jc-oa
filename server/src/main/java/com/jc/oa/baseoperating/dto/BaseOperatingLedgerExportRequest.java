package com.jc.oa.baseoperating.dto;

/**
 * 基地经营台账导出 CSV 请求（POST /api/base-operating/ledger/export）。
 */
public record BaseOperatingLedgerExportRequest(
        Long baseId,
        String month,
        Long categoryId,
        String status,
        Boolean hasDiff,
        String recordType,
        String kw) {
}
