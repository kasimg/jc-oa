package com.jc.oa.supplier.dto;

/** POST /api/supplier/delete-apply 回执: 审批单 id (在途期间供应商写锁以审批单 status=1 为准)。 */
public record SupplierDeleteApplyResult(String formId) {
}