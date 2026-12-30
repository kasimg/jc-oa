package com.jc.oa.settle.dto;

/**
 * 经营看板导出请求 (POST /api/operating/export): 与当前看板视图同筛选/同期间/同分组视图与排序.
 * view 空=项目总览 overview; 其余取 operatingAnalysis 视图词面.
 */
public record OperatingExportRequest(String view, String dimension, String sort,
        String periodType, String month, String from, String to, String project, String customer,
        String industry, String owner, String supplier, String payer, String asOf,
        String accountingState, String colFilters, String sortKey, String sortDir) {

    public OperatingExportRequest(String view, String dimension, String sort,
            String periodType, String month, String from, String to, String project, String customer,
            String industry, String owner, String supplier, String payer, String asOf,
            String accountingState) {
        this(view, dimension, sort, periodType, month, from, to, project, customer,
                industry, owner, supplier, payer, asOf, accountingState, null, null, null);
    }
}
