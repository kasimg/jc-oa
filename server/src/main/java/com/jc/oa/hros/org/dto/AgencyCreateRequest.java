package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/org/chart/agency 请求体 (原站 agency/create 只收 name, §7.10)。
 * type 固定 4 由服务端置值, 不接受前端传入。
 */
public record AgencyCreateRequest(
        @NotBlank(message = "管理机构名称为必填")
        @Size(max = 100, message = "管理机构名称过长")
        String name) {
}
