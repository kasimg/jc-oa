package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/org/position/merge 请求体 (原站 job_title/merge, §7.3 seq=256~257)。
 * 语义与部门合并相反: 源岗位对外物理消失 (逻辑删), 源岗位员工改挂目标岗位, 目标岗位保留。
 */
public record PositionMergeRequest(
        @NotBlank(message = "源岗位 id 为必填") String srcId,
        @NotBlank(message = "目标岗位 id 为必填") String destId) {
}
