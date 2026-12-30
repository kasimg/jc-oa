package com.jc.oa.pricinghistory.dto;

/** 历史计价台账导出筛选 (POST /api/pricingHistory/export): 与列表同判据, 兼承表头筛选/排序, 空 = 不筛 */
public record PricingHistoryExportRequest(String project, String customer, String supplier,
        String from, String to, String dataType, String unit, String condition, String side,
        String entryKind, String base, String executionDetailId,
        String colFilters, String sortKey, String sortDir) {

    public PricingHistoryExportRequest(String project, String customer, String supplier,
            String from, String to, String dataType, String unit, String condition, String side,
            String entryKind, String base, String executionDetailId) {
        this(project, customer, supplier, from, to, dataType, unit, condition, side,
                entryKind, base, executionDetailId, null, null, null);
    }
}
