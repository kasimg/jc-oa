package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/project/delete-apply 请求体: 项目编号 (project-yyyyMMdd-N) + 删除原因 (Validator 判必填)。 */
public record ProjectDeleteApplyRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        String reason) {
}