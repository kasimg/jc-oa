package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/project/advance 请求体。detail 为推进备注 (前端「项目负责人手动执行」),
 * 服务端留痕 detail = "${from} → ${to}（detail）", 下一态由服务端按 PROJ_FLOW 计算。
 */
public record ProjectAdvanceRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        String detail) {
}
