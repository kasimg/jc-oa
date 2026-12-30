package com.jc.oa.pricinghistory.dto;

/**
 * 历史计价台账检索条件 (GET /api/pricingHistory 与导出共用):
 * 项目编号/客户/供应商/基地/时间区间/数据类型/计价单位/计价条件/侧别/记录类型/记录 id/客户计价行 id/执行计价明细 id.
 */
public record PricingHistoryQuery(String project, String customer, String supplier, String from,
        String to, String dataType, String unit, String condition, String side, String entryKind,
        String id, String customerPricingId, String base, String executionDetailId) {

    public PricingHistoryQuery(String project, String customer, String supplier, String from,
            String to, String dataType, String unit, String condition, String side, String entryKind,
            String id, String customerPricingId) {
        this(project, customer, supplier, from, to, dataType, unit, condition, side, entryKind, id,
                customerPricingId, null, null);
    }
}
