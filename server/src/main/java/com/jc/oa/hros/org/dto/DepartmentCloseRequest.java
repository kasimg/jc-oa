package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/org/department/close 请求体。
 * 停用整棵子树: closeDate 必填 (§7.1 实测只有日期必填), closeReason 非必填可空。
 */
public record DepartmentCloseRequest(
        @NotBlank(message = "部门 id 为必填") String id,
        @NotBlank(message = "停用日期为必填") String closeDate,
        String closeReason) {
}
