package com.jc.oa.settle.dto;

import java.util.List;

/** 客户结算更正历史行 (来自统一业务留痕 biz_trail_record, 含原因/操作人/时间/前后内容) */
public record SettleCustomerHistoryView(String id, String action, String actionText, Integer version,
        String actorName, String operatedAt, String occurredOn, String reason, List<Change> changes) {

    /** 字段变更前后值 */
    public record Change(String field, String label, Object before, Object after) {
    }
}
