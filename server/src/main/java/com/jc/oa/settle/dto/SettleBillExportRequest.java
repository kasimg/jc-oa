package com.jc.oa.settle.dto;

/** 结算单导出筛选 (/bill-export): 关键词匹配单号、供应商、打款公司及可见关联申请的项目名和发起人,
 *  兼承表头筛选与排序。状态用中文态词，月份用付款月，打款公司用简称。筛选结果跨页导出。
 */
public record SettleBillExportRequest(String kw, String state, String month, String payer,
        String colFilters, String sortKey, String sortDir) {

    public SettleBillExportRequest(String kw, String state, String month, String payer) {
        this(kw, state, month, payer, null, null, null);
    }
}