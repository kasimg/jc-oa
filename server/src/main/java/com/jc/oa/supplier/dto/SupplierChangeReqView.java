package com.jc.oa.supplier.dto;

import java.util.List;

/** 供应商变更单出参 (initiated_at DESC + id DESC; fields JSONB diff 数组动态结构保 List;
 *  reviewedByAcct = 审批人登录账号 (reviewer_id 反查, 旧单空串=未知 → 前端纯姓名);
 *  accountWarnings = 商务审核可见的收款账户警示 (异名/跨供应商同卡), 供应商会话恒空表。 */
public record SupplierChangeReqView(String id, String at, String by, String state,
        List<Object> fields, String reviewedBy, String reviewedByAcct, String reviewedAt,
        String rejectNote, List<String> accountWarnings) {
}
