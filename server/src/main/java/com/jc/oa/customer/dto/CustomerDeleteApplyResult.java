package com.jc.oa.customer.dto;

/** POST /api/customer/delete-apply 回执: 审批单 id (在途期间主档写锁以此为准, 前端提交后重拉行见 deletePending)。 */
public record CustomerDeleteApplyResult(String formId) {
}