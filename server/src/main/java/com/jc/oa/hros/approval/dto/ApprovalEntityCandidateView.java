package com.jc.oa.hros.approval.dto;

/** 审批域实体候选行 (project/coAccount 窄端点; id+name 两键, 零业务字段)。 */
public record ApprovalEntityCandidateView(
        String id,
        String name) {
}
