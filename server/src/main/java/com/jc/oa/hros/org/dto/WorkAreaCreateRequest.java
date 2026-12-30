package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/org/work-area/create 请求体 (原站 work_area/create: 必填 name, parent_id 可选)。
 * 层级由上级推导: 无上级 = 1 级, 第 4 级拦截 (原站 10208)。
 */
public record WorkAreaCreateRequest(
        @NotBlank(message = "区域名称为必填") @Size(max = 50, message = "区域名称过长") String name,
        String parentId) {
}
