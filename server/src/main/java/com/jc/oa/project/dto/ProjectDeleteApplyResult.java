package com.jc.oa.project.dto;

/** POST /api/project/delete-apply 回执: 审批单 id (在途期间项目写锁以审批单 status=1 为准)。 */
public record ProjectDeleteApplyResult(String formId) {
}