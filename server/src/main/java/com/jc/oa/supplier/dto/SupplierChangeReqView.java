package com.jc.oa.supplier.dto;

import java.util.List;

/** 供应商变更单出参 (initiated_at DESC + id DESC; fields JSONB diff 数组动态结构保 List;
 *  reviewedByAcct = 审批人登录账号 (reviewer_id 反查, 旧单空串=未知 → 前端纯姓名)。 */
public record SupplierChangeReqView(String id, String at, String by, String state,
        List<Object> fields, String reviewedBy, String reviewedByAcct, String reviewedAt, String rejectNote) {
}
