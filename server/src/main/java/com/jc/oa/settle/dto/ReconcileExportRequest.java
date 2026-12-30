package com.jc.oa.settle.dto;

/** 对账看板导出筛选 (POST /api/reconcile/export): 与页面筛选卡十项同判据, 兼承表头筛选/排序, 空 = 不筛 */
public record ReconcileExportRequest(String from, String to, String month, String project,
        String customer, String industry, String tag, String owner, String invoicingEntity,
        String payerEntity, String colFilters, String sortKey, String sortDir) {

    public ReconcileExportRequest(String from, String to, String month, String project,
            String customer, String industry, String tag, String owner, String invoicingEntity,
            String payerEntity) {
        this(from, to, month, project, customer, industry, tag, owner, invoicingEntity,
                payerEntity, null, null, null);
    }
}
