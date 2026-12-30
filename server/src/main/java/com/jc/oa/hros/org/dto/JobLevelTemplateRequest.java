package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/org/job-level/templates 请求体 (模板 id 枚举, 原站 POST-only 直接落库)。 */
public record JobLevelTemplateRequest(
        @NotBlank(message = "模板 id 为必填") String id) {
}
