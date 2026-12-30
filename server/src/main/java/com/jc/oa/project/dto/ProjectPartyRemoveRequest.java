package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/project/party-remove 请求体: 移除项目下已挂供应商及其全部计价条目 (ADR-0014)。
 * 原因必填 (服务层校验 PRJ-0081); 供应商档案与已有业务记录保留。
 */
public record ProjectPartyRemoveRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        @NotBlank(message = "供应商为必填") String sup,
        String reason) {
}
