package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** POST /api/org/{department,job-category}/sort 请求体 —— 移动排序一期只更新 sort 值。 */
public record OrgSortRequest(
        @NotBlank(message = "id 为必填") String id,
        @NotNull(message = "排序值为必填") Integer sort) {
}
